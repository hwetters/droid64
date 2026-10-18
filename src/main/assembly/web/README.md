# DroiD64 web services

`droid64.war` in this folder holds the DroiD64 web services and DroiD64 in the browser. The web services list, read,
add, rename and remove files of disk images and archives over HTTP, create new images and compare two of them.

It runs in a servlet container: in a container with podman or docker, which needs nothing else installed, or in
[Apache Tomcat](https://tomcat.apache.org/).

## Run it in a container

`droid64-web.sh` (`droid64-web.bat` on Windows) builds an image with Tomcat and the war, from the `Containerfile` in
this folder, and runs it with [podman](https://podman.io/) or [docker](https://www.docker.com/):

```
./droid64-web.sh start
```

The first start builds the image, which downloads the Tomcat image from Docker Hub. The services are then on
[http://localhost:8080/droid64/](http://localhost:8080/droid64/). Commands:

- `start`: build the image if needed, and start the container.
- `stop`: stop the container. It is removed when it stops.
- `restart`: stop and start, like after changing the port or heap.
- `status`: show whether it runs.
- `logs`: follow the log of Tomcat, until Ctrl+C.
- `build`: build the image again, like to get a newer Tomcat image.
- `remove`: stop the container and remove the image.

Settings, like `DROID64_WEB_PORT=8081 ./droid64-web.sh start`, or `set DROID64_WEB_PORT=8081` on Windows:

- `DROID64_ENGINE`: `podman` or `docker`. Podman is used when it is installed, and else docker.
- `DROID64_WEB_PORT`: the port on this computer, 8080 by default.
- `DROID64_WEB_HEAP`: the largest Java heap, 1g by default. See [Memory](#memory).

Each version of DroiD64 has an image of its own, `droid64-web:<version>`. The images of older versions can be removed
with `podman rmi` or `docker rmi`. With docker on Linux, the user needs to be in the `docker` group, or the script
run with `sudo`.

## Run it in Tomcat

Running it in Tomcat needs:

- Tomcat 10.1 or newer. Tomcat 9 and older use `javax.servlet` instead of `jakarta.servlet`, and don't start it.
- Java 11 or newer, from `JAVA_HOME` or the `PATH`.

Then:

1. Download Tomcat 10.1 or newer from [tomcat.apache.org](https://tomcat.apache.org/). Pick the *Core* zip or
   tar.gz, and extract it.
2. Copy `droid64.war` to the `webapps` folder of Tomcat.
3. Start Tomcat: `bin/startup.sh`, or `bin\startup.bat` on Windows. Tomcat unpacks the war into `webapps/droid64`.
4. Open [http://localhost:8080/droid64/](http://localhost:8080/droid64/). The start page documents each service, with
   `curl` examples. DroiD64 in the browser is on
   [http://localhost:8080/droid64/browser/](http://localhost:8080/droid64/browser/).
5. Stop Tomcat with `bin/shutdown.sh`, or `bin\shutdown.bat` on Windows.

To update, copy the new `droid64.war` over the old one. Tomcat deploys it again while it runs.

## At the root of the site

To have the services on `http://localhost:8080/` instead of `/droid64/`, delete the `webapps/ROOT` folder of Tomcat
and copy the war as `webapps/ROOT.war`.

## Memory

In a container, set the heap with `DROID64_WEB_HEAP`, see [Run it in a container](#run-it-in-a-container).

The services handle the disk images in memory, often with a copy of each while they are changed, and a file can be
uploaded with up to 256 MB. Large images, like Amiga hard disks (RDSK), therefore need a Java heap of several times
their size, and more when several requests are handled at the same time.

In Tomcat, set the heap in `bin/setenv.sh`, which Tomcat runs at startup if it exists:

```
export CATALINA_OPTS="-Xmx4g"
```

On Windows, in `bin\setenv.bat`:

```
set CATALINA_OPTS=-Xmx4g
```

## Port

In a container, set the port with `DROID64_WEB_PORT`:

```
DROID64_WEB_PORT=8081 ./droid64-web.sh start
```

On Windows:

```
set DROID64_WEB_PORT=8081
droid64-web start
```

The services are then on `http://localhost:8081/droid64/`. Only the port on this computer changes: in the container,
Tomcat still listens on 8080.

- The port is set when the container starts. When it already runs, use `restart` instead of `start`.
- To always use another port, set `DROID64_WEB_PORT` in the shell profile, like `export DROID64_WEB_PORT=8081` in
  `~/.bashrc`, or with `setx DROID64_WEB_PORT 8081` on Windows, which applies to new command windows.
- Ports below 1024, like 80, need root with rootless podman.
- A port which is already used, like by a Tomcat on 8080, makes the start fail with *address already in use*.

A Tomcat installed without a container also listens on port 8080. To change it, change `port="8080"` of the
`Connector` in its `conf/server.xml`, and restart Tomcat.

## DroiD64 in the browser

DroiD64 in the browser runs with [CheerpJ](https://cheerpj.com/), and programs on a disk image can be run in a C64
emulator, [EmulatorJS](https://emulatorjs.org/). The browser loads both from their servers, so it needs internet
access. The emulator needs WebGL, which in practice needs hardware acceleration turned on in the browser. It is
experimental, and depends on the browser and the graphics of the computer.
