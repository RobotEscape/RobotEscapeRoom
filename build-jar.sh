#!/bin/bash
# Rebuilds RobotEscape.jar (the file the website runs) after you change the code.
# Run from the project folder:  bash build-jar.sh
set -e
rm -rf out && mkdir out
javac --release 8 -d out src/*.java
cd out && jar cfe ../RobotEscape.jar Main *.class && cd ..
echo "Built RobotEscape.jar - upload it to GitHub to update the website."
