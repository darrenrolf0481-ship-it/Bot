# GrokBot for Android

Trusted local agents can operate GrokBot's chat workspace through a Python CLI or MCP over stdio. They can supply answers directly or ask GrokBot's configured AI to generate them.

## Connect

1. In **Settings → Local agent control**, tap **Enable local agents**. Keep the workspace open.
2. Use Python 3.9+ and [tools/grokbot.py](tools/grokbot.py) on the device. On a development computer, use `adb forward tcp:48765 tcp:DEVICE_PORT` with the port shown in Settings. Use port 48765 on the computer and the displayed port on the device.
3. Enter the port and session key in the shell that launches the client. This Bash example keeps the key out of shell history.

```bash
read -rp 'Local port ' GROKBOT_PORT
read -rsp 'Session key ' GROKBOT_TOKEN
echo
export GROKBOT_PORT GROKBOT_TOKEN
python3 tools/grokbot.py status
python3 tools/grokbot.py discover
```

**Anyone with the key and port access can read, export and permanently delete conversations, change preferences and incur provider charges.** The listener uses IPv4 loopback and mutual HMAC authentication. Traffic has no additional encryption. Keep the port local. Cloud integrations still contact their respective services.

Tap **Disable local agents** to disconnect. Sign-out, workspace disposal, activity recreation or process exit also end the session. Already accepted operations can finish. Use `stop` to cancel a running generation. A new session has a new key and port. Remove a desktop forward with `adb forward --remove tcp:48765`.

## MCP

Launch the MCP host with the two environment variables above. Use its secret configuration if child processes have a filtered environment. Restart the client when the session changes. Example stdio configuration follows.

```json
{
  "mcpServers": {
    "grokbot": {
      "command": "python3",
      "args": ["/absolute/path/to/Bot/tools/grokbot.py", "mcp"]
    }
  }
}
```

## Direct calls

Pass a JSON object or use `-` to read JSON from stdin for keys and large inputs. The CLI returns `ok` and `result` on success. Errors return a nonzero exit code with `ok=false`, `error` and `message`. With `tools` on your Python path, a local agent can write both sides of a conversation without an AI key.

```python
from grokbot import call

created = call("append", {"threadId": "new", "role": "USER", "content": "What is 6 × 7?"})
thread = created["result"]["threadId"]
call("append", {"threadId": thread, "role": "ASSISTANT", "content": "42"})
call("select", {"threadId": thread})
print(call("messages", {"threadId": thread}))
```

For generation, configure a provider in Settings and run

```bash
python3 tools/grokbot.py send '{"threadId":"new","persona":"CODER","prompt":"Explain Kotlin flows"}'
python3 tools/grokbot.py status
```

Poll `status` for the returned `turnId`. Watch `streamingText` until `turnStatus` is `completed`, `failed` or `stopped`. On completion read `messages` using the thread ID and look up `replyId`. A new thread receives its ID after the first write. The workspace has one active conversation and one generation at a time. Check status before retrying timed-out writes.

| Tools | Controls |
| --- | --- |
| `status`, `threads`, `select`, `search`, `messages` | Inspect workspace, select a thread or draft, search and page through messages |
| `append`, `send`, `stop`, `retry`, `regenerate`, `persona` | Supply messages, generate replies and manage turns |
| `pin`, `rename`, `delete`, `export`, `usage` | Manage threads, export Markdown or JSON, inspect or reset session usage |
| `settings`, `set_profile`, `set_provider`, `test_provider`, `models`, `set_theme`, `set_avatar` | Configure chat and appearance. API keys are write-only |
| `skills`, `save_skill`, `activate_skills`, `delete_skill` | Create, import, update, activate or remove skills |
| `set_memory`, `memory_health`, `recall`, `remember` | Configure and use NeuralMemory |
| `github`, `transcribe` | Browse GitHub or transcribe supplied audio with Gemini |

Use `discover` for argument schemas. Attachments use `kind`, optional `name`, and either `text` for TEXT, MARKDOWN or GITHUB, or base64 `data` for IMAGE, PDF or ZIP. Requests are limited to 12 MiB including JSON. Deletion requires boolean `confirm=true`.

## Build and test

Use JDK 21, Android SDK platform 36.1, Python 3 and a standard Android debug keystore at `debug.keystore` in the project root.

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. The integration test runs the CLI and MCP client against the real listener and local SQLite workspace with simulated model transport.

* Without Firebase configuration, history stays in a separate on-device SQLite database. Select OpenRouter or OmniRouter for generated replies. There is no automatic cloud migration.
* For Google sign-in, synced history, Gemini and voice transcription, supply a matching `app/google-services.json`, Google sign-in, App Check, Firestore database ID and rules. The agent uses the signed-in account.
* See `.env.example` for optional integrations. Prefer entering private keys in Settings. Build-time secrets can be recovered from a distributed APK.
