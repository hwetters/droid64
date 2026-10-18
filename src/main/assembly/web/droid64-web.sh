#!/bin/sh
# Builds and runs the DroiD64 web services in a container, with podman or docker.
#   ./droid64-web.sh start     build the image if needed, and start the container
#   ./droid64-web.sh stop      stop the container, which is then removed
#   ./droid64-web.sh restart   stop and start, like after changing the port or heap
#   ./droid64-web.sh status    show whether it runs
#   ./droid64-web.sh logs      follow the log of Tomcat, until Ctrl+C
#   ./droid64-web.sh build     build the image again
#   ./droid64-web.sh remove    stop the container and remove the image
# Settings, like DROID64_WEB_PORT=8081 ./droid64-web.sh start:
#   DROID64_ENGINE    podman or docker, podman by default when it is installed
#   DROID64_WEB_PORT  the port on this computer, 8080 by default
#   DROID64_WEB_HEAP  the largest Java heap, 1g by default. Large Amiga hard disks need more.

DIR=$(dirname "$0")
IMAGE=droid64-web:${project.version}
NAME=droid64-web
PORT=$DROID64_WEB_PORT
[ -n "$PORT" ] || PORT=8080
HEAP=$DROID64_WEB_HEAP
[ -n "$HEAP" ] || HEAP=1g

ENGINE=$DROID64_ENGINE
if [ -z "$ENGINE" ]; then
	if command -v podman >/dev/null 2>&1; then
		ENGINE=podman
	elif command -v docker >/dev/null 2>&1; then
		ENGINE=docker
	else
		echo "Neither podman nor docker was found. Install one of them, or set DROID64_ENGINE." >&2
		exit 1
	fi
fi

is_running() {
	[ -n "$($ENGINE ps -q --filter "name=^$NAME\$")" ]
}

build() {
	$ENGINE build -t "$IMAGE" -f "$DIR/Containerfile" "$DIR"
}

start() {
	if is_running; then
		echo "$NAME already runs. Stop it first, or use restart."
		return 0
	fi
	# A new version gets an image of its own
	$ENGINE image inspect "$IMAGE" >/dev/null 2>&1 || build || return 1
	# Removed when it stops, so the next start uses the settings of then
	$ENGINE run -d --rm --name "$NAME" -p "$PORT:8080" -e "CATALINA_OPTS=-Xmx$HEAP" "$IMAGE" >/dev/null || return 1
	echo "$NAME started with $ENGINE: http://localhost:$PORT/droid64/"
}

stop() {
	if is_running; then
		$ENGINE stop "$NAME" >/dev/null && echo "$NAME stopped."
	else
		echo "$NAME does not run."
	fi
}

case "$1" in
	start)   start ;;
	stop)    stop ;;
	restart) stop; start ;;
	status)
		if is_running; then
			$ENGINE ps --filter "name=^$NAME\$"
		else
			echo "$NAME does not run."
		fi ;;
	logs)    $ENGINE logs -f "$NAME" ;;
	build)   build ;;
	remove)  stop; $ENGINE rmi "$IMAGE" ;;
	*)
		echo "Usage: $0 start|stop|restart|status|logs|build|remove" >&2
		exit 2 ;;
esac
