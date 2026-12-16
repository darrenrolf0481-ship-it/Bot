package com.example.agent

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.core.*
import com.example.data.*
import com.example.ui.chat.ChatViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentWorkspaceTest {
    private class Providers : ProviderSettings {
        override val configFlow = MutableStateFlow(AiProviderConfig())
        override suspend fun saveConfig(
            provider: AiProvider, openRouterApiKey: String, openRouterModelId: String,
            omniRouterApiKey: String, omniRouterBaseUrl: String, omniRouterModelId: String,
        ) {
            configFlow.value = AiProviderConfig(provider, openRouterApiKey, openRouterModelId,
                omniRouterApiKey, omniRouterBaseUrl, omniRouterModelId)
        }
    }

    @Test
    fun localWorkspace() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(main)
        val store = LocalChatStore(context)
        val attempts = AtomicInteger()
        val pending = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val attempt = attempts.incrementAndGet()
            if (attempt == 4) pending.await(10, TimeUnit.SECONDS)
            val payload = """{"choices":[{"delta":{"content":"Answer $attempt"}}]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (attempt == 1) 500 else 200).message("test")
                .body("data: $payload\n\ndata: [DONE]\n\n".toResponseBody()).build()
        }.build()
        val vm = ChatViewModel(store, GrokAiService(OpenRouterClient(http)), Providers(),
            NeuralMemoryPreferences(context), AgentSkillPreferences(context), AvatarPreferences(context),
            LocalChatStore.USER, "Local")
        val workspace = AgentWorkspace(context, vm)
        val feeds = CoroutineScope(main)
        workspace.subscribe(feeds)

        suspend fun call(name: String, vararg args: Pair<String, Any?>) = withTimeout(10_000) {
            workspace.dispatch(json("name" to name, "arguments" to json(*args)))
        }

        suspend fun checkError(expected: String, name: String, vararg args: Pair<String, Any?>) {
            try {
                call(name, *args)
                fail("Expected $expected for $name")
            } catch (e: AgentError) {
                assertEquals(expected, e.code)
            }
        }

        suspend fun finish(status: String) {
            val result = withTimeout(10_000) { vm.uiState.first { !it.isStreaming } }
            assertEquals(result.errorMessage, status, result.turnStatus)
        }

        try {
            checkError("configuration", "send", "threadId" to "new", "prompt" to "Hi")
            checkError("invalid_arguments", "pin", "threadId" to "bad", "pinned" to "true")
            checkError("not_found", "messages", "threadId" to "../foreign")
            call("set_profile", "defaultPersona" to "CODER", "instructions" to "Be brief")
            call("set_theme", "theme" to "LIGHT")
            call("set_avatar", "displayName" to "Test")
            val cfg = call("settings")
            assertEquals("Test", cfg.getJSONObject("avatar").getString("displayName"))
            assertEquals("LIGHT", cfg.getString("theme"))
            assertEquals("CODER", cfg.getString("defaultPersona"))
            val skill = call("save_skill", "name" to "Example", "instructions" to "Use bullets").getString("id")
            call("activate_skills", "ids" to JSONArray(listOf(skill)))
            assertEquals(skill, call("skills").getJSONArray("active").getString(0))
            call("delete_skill", "id" to skill)
            assertEquals(0, call("skills").getJSONArray("active").length())
            call("set_provider", "provider" to "OPENROUTER", "apiKey" to "secret-example")
            assertFalse(call("settings").toString().contains("secret-example"))
            checkError("invalid_arguments", "set_provider", "provider" to "OMNIROUTER", "baseUrl" to "https://example.org")
            checkError("invalid_arguments", "set_memory", "enabled" to true, "baseUrl" to "http://localhost")
            call("set_memory", "enabled" to false, "brainId" to "testing")
            assertEquals("testing", call("settings").getJSONObject("memory").getString("brainId"))

            val first = call("send", "threadId" to "new", "prompt" to "Hello", "kind" to "TEXT", "text" to "file")
            finish("failed")
            call("retry", "turnId" to first.getLong("turnId"))
            finish("completed")
            val id = call("status").getString("threadId")
            val target = "threadId" to id
            val messages = call("messages", target).getJSONArray("messages")
            assertEquals(2, messages.length())
            assertEquals("Answer 2", messages.getJSONObject(1).getString("content"))
            call("regenerate", target)
            finish("completed")
            val export = call("export", target, "format" to "JSON").getString("content")
            assertTrue(export.contains("Answer 3"))
            assertFalse(export.contains("Answer 2"))
            assertEquals(2, call("usage", "reset" to true).getJSONArray("turns").length())
            call("rename", target, "title" to "Example")
            call("pin", target, "pinned" to true)
            call("persona", "persona" to "DEEP")
            val saved = LocalChatStore(context).use { it.observeThreads(LocalChatStore.USER).first().single() }
            assertTrue(saved.pinned)
            assertEquals("Example", saved.title)
            assertEquals("DEEP", saved.persona)

            val slow = call("send", target, "prompt" to "Slow")
            withTimeout(10_000) { while (attempts.get() != 4) delay(5) }
            checkError("busy", "send", target, "prompt" to "conflict")
            call("stop", "turnId" to slow.getLong("turnId"))
            finish("stopped")
            call("send", target, "prompt" to "Next")
            pending.countDown()
            finish("completed")
            assertTrue(call("export", "format" to "MARKDOWN").getString("content").contains("Answer 5"))
            checkError("invalid_arguments", "delete", target, "confirm" to false)
            call("delete", target, "confirm" to true)
            assertEquals(0, store.observeThreads(LocalChatStore.USER).first().size)

            val port = LocalAgentServer().use { server ->
                server.start(workspace::dispatch)
                val script = File("../tools/check_agent.py")
                assertTrue(script.absolutePath, script.isFile)
                val test = ProcessBuilder("python3", script.absolutePath).redirectErrorStream(true).apply {
                    environment()["GROKBOT_TOKEN"] = server.token
                    environment()["GROKBOT_PORT"] = server.port.toString()
                }.start()
                if (!test.waitFor(45, TimeUnit.SECONDS)) {
                    test.destroyForcibly()
                    fail("MCP test timed out")
                }
                assertEquals(test.inputStream.bufferedReader().readText(), 0, test.exitValue())
                server.port
            }
            assertTrue(runCatching { Socket("127.0.0.1", port).close() }.isFailure)
        } finally {
            pending.countDown()
            feeds.cancel()
            vm.viewModelScope.cancel()
            store.close()
            Dispatchers.resetMain()
            main.close()
        }
    }
}
