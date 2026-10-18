# DroiD64

DroiD64 is a graphical file manager for D64, D67, D71, D80, D81, D82, D88, D90, T64, LNX, ADF and FAT12 files.
This is a file manager for disk-images suitable for the Commodore 64 and others.
These disk-images are usually stored as .D64 files having a size of 174848 bytes.
The idea with DroiD64 is to make life easier for Commodore 64 fans, especially for those using MAC and Linux systems as there are tools available for Windows anyway.

See the DroiD64 homepage at [http://droid64.sourceforge.net/](http://droid64.sourceforge.net/).

## Supported image file formats:

- D64 - C1541
- D67 - C2040
- D71 - C1571
- D80 - C8050
- D81 - C1581
- D82 - C8250
- D88 - C8280
- D90 - D9060/D9090
- T64 - C1530
- CP/M read only on D64, D71 and D81
- All formats above as gzipped
- Zip files
- Rar files
- Lha files
- LNX
- ADF - Amiga Disk File
- RDSK - Amiga hard disk with a rigid disk block (RDB) files.
- FAT12 - MSDOS

## System requirements

Java 11 runtime or newer. Download [Adoptium JDK](https://adoptium.net/temurin/releases/) or [Oracle JDK](http://java.oracle.com).

DroiD64 version 0.98 is the last version known to work with a Java 11 runtime.
DroiD64 version 0.17b is the last version known to work with a Java 8 runtime
The next version of DroiD64 will probably require Java 25 runtime.

## Running DroiD64

1. Download `droid64-<version>-bin.zip` (or `.tar.gz`) from the DroiD64 homepage.
2. Extract it somewhere, like your home folder or `C:\Programs`. It makes a folder `droid64-<version>` with the
   DroiD64 jar, a `lib` folder with the libraries it uses, the start scripts, and the user manual as `manual.pdf`.
3. Start DroiD64 with the start script in that folder:
   - Windows: `droid64.bat`, for example by double-clicking it.
   - Linux, macOS and other Unix systems: `./droid64.sh`.

A release which includes the [web services](#web-services) also has a `web` folder with `droid64.war`, to run in
Tomcat 10.1 or newer, or in a container with podman or docker: `web/droid64-web.sh start` (`droid64-web.bat` on
Windows). `web/README.md` in that folder tells how.

Earlier versions of DroiD64 were one self-contained jar file. Now the jar needs the libraries in the `lib` folder next
to it, so the start scripts are the easiest way to start it. They work from any folder, and pass their arguments on:
a file or folder to open in the left panel, and one for the right panel. `java -jar droid64-<version>.jar` also works,
as long as the `lib` folder stays next to the jar.

### A larger Java heap

Java uses at most a quarter of the computer's memory by default. Large disk images, like Amiga hard disks (RDSK), and
large archives need more: DroiD64 says so when an image doesn't fit, and Help, About shows the heap. The start scripts
take the largest heap from `DROID64_HEAP`, like 4g for 4 GB:

- Linux and macOS: `DROID64_HEAP=4g ./droid64.sh`
- Windows, in a command prompt: `set DROID64_HEAP=4g`, then `droid64.bat`

To always use a larger heap, set it in the start script: remove the `#` from the line `# DROID64_HEAP=4g` in
`droid64.sh`, or the `rem` from the line `rem set DROID64_HEAP=4g` in `droid64.bat`, and change 4g if needed.

## Compilation

DroiD64 uses jLHA for Lha archives, which is not on Maven Central, so it is built and installed first, once:

```
git clone https://github.com/kclarknz/jLHA.git
cd jLHA
mvn clean install -Dmaven.compiler.release=11
cd ..
```

Then, in the DroiD64 folder:

```
mvn clean install assembly:single
```

This builds DroiD64, installs its jar in the local Maven repository (the web services use it), and makes the
release files `target/droid64-<version>-bin.zip` and `.tar.gz`, which are started as in
[Running DroiD64](#running-droid64).

To have the [web services](#web-services) in the release files too, as `web/droid64.war`:

```
mvn clean install -P dist
```

This also builds `droid64-web`, after the jar is installed, and runs its tests unless `-DskipTests` is given.

### Run DroiD64 with Maven

Maven can also build DroiD64 and start it from the source folder, with the libraries from the local Maven
repository:

```
mvn package -P run-droid64 -DskipTests
```

Maven waits until DroiD64 is closed. Options:

- `-Ddroid64.heap=4g`: the largest Java heap, 1g by default.
- `-Ddroid64.uiscale=2.0`: the scale of the user interface, 1.0 by default, for screens with many pixels.

## Web services

The web services in `droid64-web` list, read, add, rename and remove files of disk images and archives over HTTP,
create new images and compare two of them. The Swagger start page documents each service, with `curl` examples.

If using it, do *not* expose it to public internet.
Its purpose is to make it easier to integrate DroiD64 with other applications

### Run them with Maven

Maven builds `droid64.war` and runs it in Tomcat, which it downloads from Maven Central the first time:

```
mvn clean install
mvn clean install -P run-web -DskipTests -f droid64-web
```

The web services are then on [http://localhost:8080/droid64/](http://localhost:8080/droid64/), and
[http://localhost:8080/](http://localhost:8080/) goes there too. Ctrl+C stops Tomcat.

The `run-web` profile installs the DroiD64 jar of the root project before it builds the web services, so they
always use the current code. The first `mvn clean install` is only needed once, before Maven has the jar at all.

Options:

- `-Ddroid64.web.port=8088`: the HTTP port, 8080 by default. Tomcat also uses port 8205 to be stopped.
- `-Ddroid64.web.heap=4g`: the largest Java heap of Tomcat, 2g by default.

The services handle the disk images in memory, often with a copy of each while they are changed, and a file can be
uploaded with up to 256 MB. Large images, like Amiga hard disks (RDSK), therefore need a heap of several times their
size, and more when several requests are handled at the same time. For example:

```
mvn clean install -P run-web -DskipTests -Ddroid64.web.heap=4g -f droid64-web
```

### DroiD64 in the browser

The web services also serve the DroiD64 GUI, which runs in the browser with [CheerpJ](https://cheerpj.com/), on
[http://localhost:8080/droid64/browser/](http://localhost:8080/droid64/browser/). Programs on a disk image can be run
there in a C64 emulator: [EmulatorJS](https://emulatorjs.org/) with its cores of [VICE](https://vice-emu.sourceforge.io/).
The browser loads CheerpJ and EmulatorJS from their servers, so it needs internet access.

Running DroiD64 and VICE in the browser is experimental, and your mileage may vary: it depends on the browser, its
version and the graphics of the computer.

The emulator draws with WebGL, so it needs a browser with WebGL and, in practice, hardware acceleration turned on.
Without it, browsers may have no WebGL at all, and the emulator says that WebGL is not available.

- Chrome and Edge: Settings, System, *Use graphics acceleration when available*. `chrome://gpu` (`edge://gpu`) shows
  whether WebGL is hardware accelerated.
- Firefox: Settings, General, Performance, *Use hardware acceleration when available*, which shows when *Use
  recommended performance settings* is unchecked. `about:support` shows the WebGL status under Graphics.

Restart the browser after changing it. Chrome also turns WebGL off for a page after a graphics problem: reload the
page, or restart the browser, if the emulator stops working.

### Deploy them to a Tomcat server

`droid64-web/target/droid64.war` can be deployed to Tomcat 10.1 or newer, by copying it to the `webapps` folder.
A release built with `-P dist` has the war, and the steps in `web/README.md`
([src/main/assembly/web/README.md](src/main/assembly/web/README.md) in the sources).
The services are then on `http://host:8080/droid64/`. The heap of Tomcat is set in `bin/setenv.sh`
(`bin/setenv.bat` on Windows), which Tomcat runs at startup if it exists:

```
export CATALINA_OPTS="-Xmx4g"
```
