#!/bin/sh
# Starts DroiD64 with the jar and the lib folder next to this script.
# The largest Java heap is Java's default, a quarter of the memory, unless DROID64_HEAP is set, like:
#   DROID64_HEAP=4g ./droid64.sh
# Large disk images, like Amiga hard disks, need a larger heap. To always use one, set it here instead:
# DROID64_HEAP=4g

DIR=$(dirname "$0")
if [ -n "$DROID64_HEAP" ]; then
	exec java -Xmx$DROID64_HEAP -jar "$DIR/droid64-${project.version}.jar" "$@"
fi
exec java -jar "$DIR/droid64-${project.version}.jar" "$@"
