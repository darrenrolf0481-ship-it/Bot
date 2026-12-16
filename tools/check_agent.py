"""Exercise the real stdio client against the test workspace started by AgentWorkspaceTest."""
import json
import os
import subprocess
import sys
from pathlib import Path

from grokbot import call

cli = [sys.executable, str(Path(__file__).with_name("grokbot.py"))]
bad = subprocess.run(cli + ["status"], capture_output=True, text=True,
                     env={**os.environ, "GROKBOT_TOKEN": "00" * 32}, timeout=10)
assert bad.returncode == 1 and "authentication failed" in json.loads(bad.stdout)["message"]
assert json.loads(subprocess.check_output(cli + ["status"], timeout=10))["ok"]

with subprocess.Popen(cli + ["mcp"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as mcp:
    def rpc(method, **params):
        payload = {"jsonrpc": "2.0", "id": 3, "method": method, "params": params}
        print(json.dumps(payload), file=mcp.stdin, flush=True)
        reply = json.loads(mcp.stdout.readline())
        assert reply["id"] == 3 and "result" in reply, reply
        return reply["result"]

    assert "tools" in rpc("initialize", protocolVersion="2025-06-18")["capabilities"]
    print('{"jsonrpc":"2.0","method":"notifications/initialized"}', file=mcp.stdin, flush=True)
    tools = rpc("tools/list")["tools"]
    assert {t["name"] for t in tools} >= {"send", "status", "append", "settings", "delete", "export"}
    assert all(t["inputSchema"]["additionalProperties"] is False for t in tools)

    def invoke(name, **arguments):
        result = rpc("tools/call", name=name, arguments=arguments)
        assert not result["isError"], result
        return json.loads(result["content"][0]["text"])

    uid = invoke("append", threadId="new", role="USER", content="Hello ☀")["threadId"]
    invoke("append", threadId=uid, role="ASSISTANT", content="Hello from an agent")
    rows = invoke("messages", threadId=uid)["messages"]
    assert [r["content"] for r in rows] == ["Hello ☀", "Hello from an agent"]
    assert rpc("tools/call", name="delete", arguments={"threadId": uid, "confirm": "true"})["isError"]
    assert len(invoke("threads")["threads"]) == 1
    invoke("delete", threadId=uid, confirm=True)
    mcp.stdin.close()
    assert mcp.wait(timeout=10) == 0

assert call("bogus")["error"] == "unknown_tool"
assert call("status", {"userId": "foreign"})["error"] == "invalid_arguments"
