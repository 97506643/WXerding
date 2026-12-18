#!/usr/bin/env python3
"""Compatibility command: IPC/handshake was removed in 0.4.1.
Runs the replacement real local repository tests. No Android IPC claim is made.
"""
from pathlib import Path
import runpy
runpy.run_path(str(Path(__file__).with_name('verify-local-settings.py')), run_name='__main__')
