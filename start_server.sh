#!/usr/bin/env bash
# Run the BoloSahayak server on this computer and reach it from your phone.
cd "$(dirname "$0")/backend" && exec python3 run_server.py "$@"
