#!/usr/bin/env python3
"""GrokBot local CLI and MCP stdio server. Uses only the Python standard library."""
import argparse
import hmac
import json
import os
import secrets
import socket
import struct
import sys


def call(name, arguments=None):
    try:
        port = int(os.environ["GROKBOT_PORT"])
        key = bytes.fromhex(os.environ["GROKBOT_TOKEN"])
        if len(key) != 32 or not 1 <= port <= 65535:
            raise ValueError
    except (KeyError, ValueError):
        raise ValueError("Set GROKBOT_PORT and GROKBOT_TOKEN from Settings.") from None
    request = {"name": name, "arguments": {} if arguments is None else arguments}
    data = json.dumps(request, ensure_ascii=False, allow_nan=False).encode()
    if len(data) > 12 * 1024 * 1024:
        raise ValueError("Request exceeds 12 MiB.")

    with socket.create_connection(("127.0.0.1", port), timeout=5) as sock:
        nonce = secrets.token_bytes(32)
        sock.sendall(nonce)
        with sock.makefile("rb") as stream:
            hello = stream.read(64)
            challenge = nonce + hello[:32]
            expected = hmac.digest(key, b"server" + challenge, "sha256")
            if not hmac.compare_digest(hello[32:], expected):
                raise ValueError("Session authentication failed. Check port and token.")
            proof = hmac.digest(key, b"client" + challenge, "sha256")
            sock.sendall(proof + struct.pack(">I", len(data)) + data)
            sock.settimeout(100)
            body = stream.read()
            if not body:
                raise ValueError("Session closed. Check status before retrying writes.")
            return json.loads(body)


def handle_rpc(request):
    if not isinstance(request, dict) or request.get("jsonrpc") != "2.0":
        return rpc_error(None, -32600, "Invalid JSON-RPC request.")
    if "id" not in request:
        return None
    uid = request["id"]
    method = request.get("method")
    params = request.get("params", {})
    if not isinstance(params, dict):
        return rpc_error(uid, -32602, "Expected object parameters.")
    if method == "initialize":
        supported = ("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
        version = params.get("protocolVersion")
        result = {
            "protocolVersion": version if version in supported else supported[0],
            "capabilities": {"tools": {}},
            "serverInfo": {"name": "grokbot", "version": "1.0"},
        }
    elif method == "ping":
        result = {}
    elif method == "tools/list":
        response = call("discover")
        if not response["ok"]:
            return rpc_error(uid, -32000, response["message"])
        result = response["result"]
    elif method == "tools/call":
        name = params.get("name")
        args = params.get("arguments", {})
        if not isinstance(name, str) or name == "discover" or not isinstance(args, dict):
            return rpc_error(uid, -32602, "Expected a tool name and argument object.")
        response = call(name, args)
        content = response["result"] if response["ok"] else response
        result = {"isError": not response["ok"], "content": [
            {"type": "text", "text": json.dumps(content, ensure_ascii=False)}
        ]}
    else:
        return rpc_error(uid, -32601, "Unknown method.")
    return {"jsonrpc": "2.0", "id": uid, "result": result}


def rpc_error(uid, code, message):
    return {"jsonrpc": "2.0", "id": uid, "error": {"code": code, "message": message}}


def serve():
    for line in sys.stdin:
        try:
            request = json.loads(line)
        except ValueError:
            reply = rpc_error(None, -32700, "Invalid JSON.")
        else:
            try:
                reply = handle_rpc(request)
            except (ValueError, OSError) as exc:
                reply = rpc_error(request.get("id"), -32000, str(exc))
        if reply is not None:
            print(json.dumps(reply), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", nargs="?", default="discover", help="tool name, discover or mcp")
    parser.add_argument("arguments", nargs="?", default="{}", help="JSON object or - for stdin")
    args = parser.parse_args()
    if args.name == "mcp":
        serve()
        return 0
    try:
        payload = json.load(sys.stdin) if args.arguments == "-" else json.loads(args.arguments)
        if not isinstance(payload, dict):
            raise ValueError("Arguments must be a JSON object.")
        response = call(args.name, payload)
    except (ValueError, OSError) as exc:
        response = {"ok": False, "error": "client", "message": str(exc)}
    print(json.dumps(response, ensure_ascii=False))
    return 0 if response["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
