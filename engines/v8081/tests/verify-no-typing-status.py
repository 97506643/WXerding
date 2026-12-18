#!/usr/bin/env python3
"""Run the real typing-status runtime subset of the shared JVM substitute harness."""
from pathlib import Path
import runpy,sys
sys.argv.append('--only-typing')
runpy.run_path(str(Path(__file__).with_name('verify-auto-original-image.py')),run_name='__main__')
