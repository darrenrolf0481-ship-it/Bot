package com.example.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.model.*
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID

/** Separate on-device history for installations built without Firebase configuration. */
class LocalChatStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "local-chat.db", null, 1), ChatStore {

    companion object {
        const val USER = "local"
        private val revision = MutableStateFlow(0L)
    }

    override fun isCurrentUser(userId: String) = userId == USER

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE profile(name TEXT, persona TEXT, instructions TEXT)")
        db.execSQL("INSERT INTO profile VALUES ('On this device','WITTY','')")
        db.execSQL("""CREATE TABLE threads(id TEXT PRIMARY KEY, title TEXT, persona TEXT,
            pinned INTEGER DEFAULT 0, created INTEGER, updated INTEGER)""")
        db.execSQL("""CREATE TABLE messages(id TEXT PRIMARY KEY, thread TEXT REFERENCES threads(id)
            ON DELETE CASCADE, role TEXT, content TEXT, persona TEXT, attached INTEGER, label TEXT, created INTEGER)""")
        db.execSQL("CREATE INDEX by_thread ON messages(thread)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unknown schema")

    private fun <T> observe(user: String, read: SQLiteDatabase.() -> T): Flow<T> =
        revision.map {
            check(isCurrentUser(user))
            readableDatabase.read()
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private suspend fun <T> write(user: String, change: SQLiteDatabase.() -> T): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(isCurrentUser(user))
                val db = writableDatabase
                db.beginTransaction()
                try {
                    db.change().also { db.setTransactionSuccessful() }
                } finally {
                    db.endTransaction()
                    revision.update { it + 1 }
                }
            }
        }

    override fun observeUserProfile(userId: String) = observe(userId) {
        rawQuery("SELECT name, persona, instructions FROM profile", null).use {
            check(it.moveToFirst())
            UserProfile(USER, it.getString(0), it.getString(1), it.getString(2))
        }
    }

    override suspend fun ensureUserProfile(userId: String, displayName: String) =
        runCatching { check(isCurrentUser(userId)) }

    override suspend fun updateUserPreferences(
        userId: String, defaultPersona: BotPersona, customInstructions: String, displayName: String?,
    ) = write(userId) {
        execSQL("UPDATE profile SET name=coalesce(?,name), persona=?, instructions=?",
            arrayOf(displayName, defaultPersona.name, customInstructions.trim().take(600)))
    }

    override fun observeThreads(userId: String) = observe(userId) {
        val sql = """SELECT id,title,persona,pinned,created,updated,
            (SELECT count(*) FROM messages WHERE thread=t.id),
            (SELECT substr(content,1,200) FROM messages WHERE thread=t.id ORDER BY rowid DESC LIMIT 1)
            FROM threads t ORDER BY pinned DESC, updated DESC, rowid DESC"""
        rawQuery(sql, null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) with(cursor) {
                    add(ChatThread(getString(0), USER, getString(1), getString(2), getInt(3) == 1,
                        getString(7).orEmpty(), getLong(6), timestamp(4), timestamp(5)))
                }
            }
        }
    }

    private fun Cursor.timestamp(index: Int) = Timestamp(Date(getLong(index)))

    override fun observeMessages(userId: String, threadId: String) = observe(userId) {
        val sql = "SELECT id,role,content,persona,attached,label,created FROM messages WHERE thread=? ORDER BY rowid"
        rawQuery(sql, arrayOf(threadId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) with(cursor) {
                    add(ChatMessage(getString(0), USER, threadId, getString(1), getString(2),
                        getString(3), getInt(4) == 1, getString(5).orEmpty(), timestamp(6)))
                }
            }
        }
    }

    override suspend fun fetchMessagesOnce(userId: String, threadId: String) =
        try {
            Result.success(observeMessages(userId, threadId).first())
        } catch (e: android.database.SQLException) {
            Result.failure(e)
        }

    private fun SQLiteDatabase.insertMessage(
        threadId: String, role: MessageRole, content: String, persona: BotPersona,
        attached: Boolean = false, label: String? = null,
    ): String {
        require(content.isNotBlank() && (role != MessageRole.USER || content.length <= MAX_USER_PROMPT_CHARS))
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        execSQL("INSERT INTO messages VALUES (?,?,?,?,?,?,?,?)",
            arrayOf<Any?>(id, threadId, role.name, content.trim(), persona.name, if (attached) 1 else 0, label, now))
        execSQL("UPDATE threads SET updated=? WHERE id=?", arrayOf<Any>(now, threadId))
        return id
    }

    override suspend fun createThreadWithUserMessage(
        userId: String, title: String, persona: BotPersona, messageContent: String,
        hasAttachment: Boolean, attachmentLabel: String?,
    ) = write(userId) {
        val id = UUID.randomUUID().toString()
        execSQL("INSERT INTO threads(id,title,persona,created) VALUES (?,?,?,?)",
            arrayOf<Any>(id, title.take(120), persona.name, System.currentTimeMillis()))
        val message = insertMessage(id, MessageRole.USER, messageContent, persona, hasAttachment, attachmentLabel)
        CreatedThreadMessage(id, message)
    }

    override suspend fun appendMessage(
        userId: String, threadId: String, role: MessageRole, content: String, persona: BotPersona,
        hasAttachment: Boolean, attachmentLabel: String?,
    ) = write(userId) { insertMessage(threadId, role, content, persona, hasAttachment, attachmentLabel) }

    override suspend fun replaceAssistantMessages(
        userId: String, threadId: String, messageIdsToDelete: List<String>, newContent: String, persona: BotPersona,
    ) = write(userId) {
        messageIdsToDelete.forEach {
            check(delete("messages", "thread=? AND id=? AND role='ASSISTANT'", arrayOf(threadId, it)) == 1)
        }
        listOf(insertMessage(threadId, MessageRole.ASSISTANT, newContent, persona))
    }

    private suspend fun edit(user: String, id: String, column: String, value: Any) = write(user) {
        compileStatement("UPDATE threads SET $column=?,updated=? WHERE id=?").use {
            it.bindString(1, value.toString())
            it.bindLong(2, System.currentTimeMillis())
            it.bindString(3, id)
            check(it.executeUpdateDelete() == 1)
        }
    }

    override suspend fun togglePinThread(userId: String, threadId: String, pinned: Boolean) =
        edit(userId, threadId, "pinned", if (pinned) 1 else 0)

    override suspend fun renameThread(userId: String, threadId: String, newTitle: String) =
        edit(userId, threadId, "title", newTitle.trim().take(120))

    override suspend fun updateThreadPersona(userId: String, threadId: String, persona: BotPersona) =
        edit(userId, threadId, "persona", persona.name)

    override suspend fun deleteThread(userId: String, threadId: String) = write(userId) {
        check(delete("threads", "id=?", arrayOf(threadId)) == 1)
    }
}
