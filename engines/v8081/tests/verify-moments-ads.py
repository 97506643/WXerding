#!/usr/bin/env python3
"""Run the real ad runtime native-contract JVM harness; not live WeChat."""
from pathlib import Path
import runpy,sys
sys.argv.append('--only-ads')
runpy.run_path(str(Path(__file__).with_name('verify-moments-retention.py')),run_name='__main__')
