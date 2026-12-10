"""Verify local storage and engine startup against an isolated profile directory."""

import json
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory


def replies(directory, commands):
    environment = dict(os.environ, JAVA_TOOL_OPTIONS=f'-Dcs380.profileDirectory="{directory}"')
    lines = "".join(json.dumps(command) + "\n" for command in commands)
    process = subprocess.run(sys.argv[1:], input=lines, text=True, env=environment,
                             stdout=subprocess.PIPE, check=True, timeout=60)
    responses = [json.loads(line) for line in process.stdout.splitlines()]
    assert len(responses) == len(commands), responses
    assert all(reply["ok"] for reply in responses), responses
    return [reply["data"] for reply in responses]


def verify(directory):
    lobby, accounts, created = replies(directory, [
        {"op": "lobby", "seats": []}, {"op": "profiles"},
        {"op": "register", "name": "Smoke", "password": "smoke123"},
    ])
    assert lobby["bots"] == 6 and not lobby["canStart"]
    assert accounts == [] and created["balance"] == "2000"
    assert (Path(directory) / "profiles.db").is_file()
    account = created["accountId"]
    profiles, signed_in, funded = replies(directory, [
        {"op": "profiles"}, {"op": "login", "accountId": account, "password": "smoke123"},
        {"op": "lobby", "seats": [{"accountId": account, "seat": 5, "buyIn": "400"}]},
    ])
    assert profiles == [{"accountId": account, "name": "Smoke"}]
    assert signed_in["balance"] == "2000" and signed_in["history"] == []
    assert funded["canStart"] and funded["bots"] == 5


if __name__ == "__main__":
    with TemporaryDirectory(prefix="river-room-smoke-") as profiles_directory:
        verify(profiles_directory)
