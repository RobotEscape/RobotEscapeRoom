#!/bin/bash
# Compiles and runs the game. In Codespaces, open the "Ports" tab -> port 6080 to see the window.
cd "$(dirname "$0")/src"
mkdir -p ../out
javac -d ../out *.java && DISPLAY=${DISPLAY:-:1} java -cp ../out Main
