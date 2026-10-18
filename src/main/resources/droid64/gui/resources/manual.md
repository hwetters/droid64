# DroiD64 v${project.version} User Manual

## Contents

- [1. Introduction](#1-introduction)
- [2. Disk image formats](#2-disk-image-formats)
- [3. Plugins](#3-plugins)
- [4. Operations](#4-operations)
- [5. Databases](#5-databases)
- [6. DroiD64 settings](#6-droid64-settings)
- [7. Bookmarks](#7-bookmarks)


## 1. Introduction

DroiD64 is an application used to work with disk images files from the Commodore 64, Commodore 128, Commodore VIC20, Commodore PET and various emulators of this family of computers.
DroiD64 is written in Java to be portable to the various platforms supported by Java. Java 11 runtime or higher is required.

This software works with disk images, and there might be technical deviations in the formats. 
Sometimes on purpose by a developer of a certain software package and sometimes by rare Commodore hardware.
Having said this, it is impossible to test and verify every possible variation of disk images in use, so DroiD64 could have bugs and might damage your files.
Much efforts has been spent testing this software, but there could still be bugs left. Use DroiD64 with a little caution and keep a backup of your valuable files.
There are no guarantees for anything when using this software. 
However, I use it myself and I have managed pretty well so far. Don't hesitate contacting us if you find any bugs.

The paths mentioned in this document are examples and may or may not match your computer.

### 1.1 DroiD64 command line

It is recommended, but not required, to increase the java heap size to decrease the risk of running low on java heap memory. Especially, if you are working with ADF hard disk partition images.
How to do this depends on your operating system and the way you start DroiD64. Disk images, and files in archives and on FTP servers, are only read when the heap has room for them and a copy; otherwise a message says how to start DroiD64 with a larger heap.

Example commandline for Linux, UNIX and similar operating systems with a MySQL database driver:
```
  java -Xmx1024m -classpath /opt/lib/mysql-connector-j-8.3.0/mysql-connector-j-8.3.0-bin.jar:droid64-${project.version}.jar droid64.DroiD64
```

Example commandline for Microsoft Windows with a MySQL database driver:
```
  java -Xmx1024m -classpath C:\mysql-connector-j-8.3.0\mysql-connector-j-8.3.0.jar;droid64-${project.version}.jar droid64.DroiD64
```

DroiD64 has two optional commandline arguments for specifying a file or directory to be opened in the left and right panel.

## 2. Disk image formats

| Type | Drive | Description |
| ---- | ----- | ----------- |
| D64  | C1541 | The standard C64 5.25 inch floppy disks, single sided with 160 kB on each side. It has 35 tracks with between 17 and 21 sectors. |
| D67  | C2040 | A format similar to D64, but this was used by the first Commodore disk drive and has DOS version 1. It has 35 tracks with between 17 and 21 sectors. |
| D71  | C1571 | The double sided D64 format used primarily on the Commodore 128. It is organized as 70 tracks with between 17 and 21 sectors. |
| D80  | C8050 | A 5.25 inch format, single sided with 520 kB on each side. It has 77 tracks with between 23 and 29 sectors. |
| D81  | C1581 | A 3.5 inch format, double sided with 800kB in total. It has 80 tracks with 40 sectors. |
| D82  | C8250 | The double sided D80, with a total of 1040 kB. It is organized as 154 tracks with between 23 and 29 sectors. |
| D88  | C8280 | A 8 inch double sided format with 1001 kB in total. It has 77 tracks with 26 sectors on each side. |
| T64  | C1530 | The tape format used in several emulators. |
| D90  | D9060 | A Commodore 6.4 MB hard disk. It has 153 tracks, 32 sectors and 4 heads. |
| D90  | D9090 | A Commodore 9.6 MB hard disk. It has 153 tracks, 32 sectors and 6 heads. |
| LNX  |       | The LiNX disk archive format. |
| ADF  |       | Amiga disks: usually 3.5" 880 kB double density floppies, but also high density floppies and hard disk partition images. Directories can be browsed, and the disk ID shows the file system (DOS0 to DOS7). All of them can be written, OFS and FFS, also in international mode, with a directory cache or with long names: files are copied to them, renamed and deleted, directories made and empty ones deleted, and the disk renamed. Disks whose bitmap is not valid are read-only. New 880 kB disks can be created with any of these file systems, see New Disk. Directories are copied with everything in them. Files copied to another Amiga disk keep their protection bits, dates and comments, and files copied to a Commodore or CP/M disk get names and file types like files of the file system. |
| RDSK |       | Amiga hard disk images with a rigid disk block (RDB), with the extension .rdsk or .hdf, or .rdsk.gz or .hdf.gz when compressed. They list their partitions (DH0, DH1 and so on) with the file system of each. A partition is opened like a directory, and written like an ADF disk. A partition copied from the list, or dragged out, is written as an ADF image of its own, like DH0.adf. A partition copied to the list of another hard disk goes into the partition of its name, and into an open partition or directory it becomes a directory. New hard disks of up to 2047 MB can be created, with the partitions given in a table, see New Disk. |
| Zip, Rar, Lha, Lzx |  | Archives are browsed like folders: their folders, and archives and disk images within them, can be opened without extracting them. Rar versions 4 and 5, with or without password, also with encrypted file names. Lha archives have the extension .lha or .lzh. Lzx is the Amiga archive format. |
| CP/M |       | Formatted D64, D71 and D81 images can be read, and new empty CP/M images can be created. Files can be copied to them, renamed and deleted, with CP/M names like HELLO.TXT in user area 0. The disk name, the BAM and the order of the files are not changed. |
| FAT12 |      | MSDOS formatted DD and HD floppies. |

## 3. Plugins

Plugins in DroiD64 are used to call external programs on your computer.
This can be any kind of program, e.g. OpenCBM utilities to read/write images to and from real Commodore disk drives or the VICE emulator.

A plugin definition consist of several configurable fields. 

- **label** - The text on the button. 
- **command** - The program which will be executed.
- **arguments** - Command line arguments forwarded to your command.
- **description** - The tooltip explaining what the plugin does.
- **fork new thread** - Checkbox, which when checked will make the plugin to execute in the background. Otherwise, DroiD64 will be blocked waiting for the plugin to terminate.

These are keywords which may be used in the arguments:

- *{Image}* - The filename of the disk image. E.g. ```/some/where/image.d64```
- *{Files}* - The names of the selected files. E.g. ```file1 file2 file3```
- *{ImageFiles}* - Similar to <i>{Files}</i> but each file is prefixed by the <i>image</i>: E.g. ```/some/where/image.d64:file1 /some/where/image.d64:file2```. When used with VICE it will autostart the selected file.
- *{Target}* - The path of the the other disk pane.
- *{NewFile}* - Opens a file dialog asking for a name for a new disk image.
- *{ImageType}* - Type of image (D64, D67, D71, D80, D81 D82, D88, D90, T64, LNX).
- *{DriveType}* - Type of drive used for the image (1541, 1571, 1581, 4250, 8250, 8280, 9000).
- *{ExtArguments}* - Extra arguments which are configured on bookmarks. This can be used to customize a plugin for a certain bookmark.

When the disk image is opened from an archive, an FTP server or a D81 partition, it is first written to a temporary disk image, which the plugin gets. The files of a D81 partition are put in the root directory of that image.

### 3.1 Example:

Starting the VICE C64 emulator with disk image disk image mounted and autostart the selected file.

| Field            | Example                              |
| :--------------- | :----------------------------------- |
| Label:           | VICE 64                              |
| Command:         | x64                                  |
| Arguments:       | -drive8type {DriveType} {ImageFiles} |
| Description:     | Invoke VICE 64 emulator              |
| Fork new thread: | [X]                                  |

## 4. Operations

### 4.1 Disk image operations

**Load Disk**
: Opens a file dialog for selecting a disk image to be loaded into active panel.

**Unload/Parent**
: Unload a mounted disk image, or change to parent folder.

**New Disk**
: Opens a dialog for creating a new blank disk image. It shows what can be given for the selected image type: a disk name and ID for Commodore disks (and for D64, D71 and D81 whether it is formatted for CP/M), a name for T64 tapes, nothing for CP/M disks, and a volume name and file system for ADF disks. For an RDSK image (an Amiga hard disk), it has a table of the partitions: fill in the drive name, size in MB, file system and volume name, and Add a partition after the others, or select one to Change or Remove it. It starts with DH0, 100 MB of FFS named Workbench, and a hard disk needs a partition, so the last one can't be removed. The first partition is bootable, and a partition without a volume name is named like its drive. Each volume needs a name of its own, as AmigaDOS finds volumes by their names.

**Mirror**
: Opens the same folder/image as in the inactive file panel.

**BAM**
: Open block allocation map. When double clicking a sector when in *view* mode, a hexdump of the sector will be shown.
: The hex viewer has navigation fields at the top to allow you choose which track and sector to view. If you select one byte in the table which is a valid track number and if the selected byte is directly followed by a value which is a valid sector number, then a button with the track/sector is enabled. Pressing this button jump to that block. This is a convenient way to analyze a disk image. When in **edit** mode you can toggle a sector between allocated and free.

**Validate Disk**
: The validation feature of DroiD64 will scan the opened disk image for problems. Problems like:
:   - Sectors which are allocated, but not used by any file.
:   - Sectors which are free, but used by a file.
:   - Cyclic sector references on directory track.
:   - Cyclic sector references within a file.
:   - A sector being referred to by more than one file.
:   - The free sector counter in the BAM doesn't match the sectors used by files.
: DroiD64 is able to correct these problems, ***but*** on some disks these deviations are on purpose and required by the program(s) on the disk. Some games, megademos and other copy protected software depend on these errors to work. When in doubt, make backups or leave the validation errors.

**Rename Disk**
: Opens a rename dialog asking for a new name and disk ID for the mounted image. The name shows PETSCII like file names, with _ for the left arrow and ~ for pi in the C64 font. Characters which are left as they were keep their PETSCII codes.

**Print Directory**
: Print the current file listing.

**Open same as other**
: In the active file panel, open the same folder or image is in the inactive file panel.


### 4.2 File operations

**Copy File**
: Copy selected file(s) to the disk image or folder of the other panel. When copying files to a disk image, file name extensions in the *extension removal* setting will be truncated. When a file with the same name is already there and the *Confirm Overwrite* setting is on, you are asked whether to overwrite it, skip it or cancel the copy, with *Overwrite all* and *Skip all* when several files are copied. In a disk image the old file is deleted after the new one is saved, like `@:` in CBM DOS, so the disk needs room for both. Copying a file onto itself, with the same folder or image in both panels, fails. Files dropped from the desktop are asked about in the same way. A REL file (.rel) without the record length of a PC64 file (.r00) asks for its record length, with a guess from the empty records in it, and gets side sectors. Cancelling skips the file.
:   - Between disk images, GEOS files keep their info block and the records of VLIR files, and REL files get new side sectors. A D81 partition (CBM file) is copied to another D81 with its directory, files and BAM, and moved to free tracks when its own are used.
:   - To a folder, a GEOS file is written as a Convert file (.cvt), with its info block and records, and a REL file as a PC64 file (.r00), with its name and record length. Other files are written as their data, with the file type as extension, like game.prg. A partition is written as its tracks.
:   - To a disk image, a Convert file is saved as the GEOS file in it, and a PC64 file (.p00, .s00, .u00, .r00) as the file in it, with its Commodore name, and a REL file with its record length.

**Drag and drop**
: Drag files to the other panel to copy them, like with **Copy File**. A disk image is not copied into a disk image. Drag files out of a disk image or an archive to the desktop or a file manager to get them as files, written like **Copy File** writes them to a folder. Folders in archives are dragged with their files. A text editor gets the listing of the dragged files. Files on FTP servers are downloaded when they are dropped, with the progress shown for slow downloads and a button to cancel them. Folders on FTP servers are not dragged out, only files.

**New File**
: Opens a dialog for creating a new empty file.

**Delete File**
: Delete selected file(s).

**Rename File**
: Rename selected file(s). With the C64 font, _ is the left arrow (←) and ~ is pi (π). A name which is kept, like when only the file type is changed, keeps its PETSCII codes. On an Amiga disk, the dialog also has the comment of the file or directory, of up to 79 characters, and its protection bits as boxes: hold, script, pure and archived, and readable, writable, executable and deletable.

**MD5 checksum**
: Print the selected file(s) MD5 checksum on the console. Useful to compare files.

**Compare**
: Compare two entries, which are selected in the two panels together: one in each panel, or two in one of them. Two disk images, archives, folders, partitions or directories are compared with everything in them, and two files by their types, sizes and checksums, also when their names differ. A dialog shows whether they are of the same type and identical, and each entry which only one of them has or which differs, and how. The item is enabled when exactly two entries are selected.

**Makedir**
: Create a directory in local file system. The D81 disk images supports partitions (CBM files), and if a d81 image is mounted, a new partition can be created.

### 4.3 View operations

**View Image**
: Open selected file(s) in the Koala paint viewer. The mouse wheel zooms around the mouse pointer, and dragging with a mouse button held moves a zoomed image. A click shows the next selected image. The zoom box next to the buttons shows the zoom in percent, and zooms to a chosen or typed percentage.

**View Hex**
: Open the selected file in a hexdump viewer. The hexdump viewer can also show MOS 6510 disassembled code of the file. Including the illegal opcodes.
: A block opened from the BAM view can be changed: type hex values in the byte cells, or characters in the ASCII column, where the character of the selected byte is highlighted. **Apply** saves the image.
: **C64 mode** shows the text with the C64 font as PETSCII, and characters are typed as on the C64 keyboard: a letter is the letter, and a shifted letter is the graphic character of the key. £, ^ and _ give the pound, up arrow and left arrow.

**View Text**
: View the selected file as a text file.

**Open As**
: In the menu of the file list (right click), open the first selected file as a disk image of the type picked in the submenu, whatever its name. Like the WHDLoad disks Disk.1 and Disk.2, which are ADF images. It works for files in folders, archives and on FTP servers. The variant of the type is found from the contents: CP/M disks, a D9060 or D9090, an Amiga floppy or hard disk, and a 720 kB or 1.44 MB floppy. The image is read as that type again when it is reloaded. A file which isn't an image of the type is not opened, and a message says why, like a size which the type doesn't have, or no AmigaDOS boot block, rigid disk block or floppy size for ADF.

**View Basic**
: View the selected file as a BASIC listing. BASIC V2 to V7 is supported. Like LIST on a C64, the listing ends where the BASIC program ends, also when machine code follows it.

### 4.4 FTP servers

Enter an FTP URL in the path field of a file panel, and press Enter, to browse a folder on an FTP server:
```ftp://[user[:password]@]host[:port]/path```. Without a user, DroiD64 logs in anonymously. E.g. ```ftp://ftp.zimmers.net/pub/cbm/c64/```

- Double click a folder to open it, and **..** to go up. Above the top folder of the server, the panel returns to the folder on your computer.
- Double click a disk image or an archive to open it. It is downloaded, and opened without being saved on your computer.
- Copy files from the server to a disk image or a folder on your computer with **Copy File**.
- An URL which names a file, like ```ftp://host/pub/game.d64```, opens its folder and then the file.
- Files on FTP servers can't be changed.
- The password is only kept in memory while DroiD64 runs. It is not shown in the path field or saved.

When a transfer takes more than 5 seconds, like on a slow server or with a large file, a dialog shows its progress. Press **Cancel** to stop it. DroiD64 waits until the transfer is done or cancelled.

### 4.5 Console

The console at the bottom of the window shows what DroiD64 does. Right click it for these options:

**Clear console**
: Remove all text from the console.

**Save console**
: Save the text in the console to a file.

**Copy to clipboard**
: Copy the selected text, or all text when nothing is selected, to the clipboard.

## 5. Databases

To enable database support it is required to provide a jar file with the database driver, which is normally supplied by the database vendor.
DroiD64 has been found to be working with the databases mentioned in the following sub chapters. 
The database support enables tracking of the contents on every opened image file and makes it possible to search for images files and the files on them.
You can still use DroiD64 without database support, but without the possibility to search for files.
Different databases use different drivers, connection URLs and syntax. These are the parameters which needs to be setup for DroiD64.

**JDBC driver class**
: This is the driver implementation java class which is provided by the database vendor. Without this, DroiD64 will not know which driver to use. This is normally provided by a jar file which must be in the java class path for DroiD64. The browse button at the right can be used to select one of the available JDBC drivers in the current class path. When the driver is changed to MySQL, PostgreSQL, H2 or Firebird SQL, and the connection URL is not one for that driver, the URL and limit type are set to the example values in the sub chapters below.

**Connection URL**
: The JDBC URL used to specify the location of your database. Typically it includes one or more of hostname, port number, file name.

**User**
: The user name used to authenticate to your database.

**Password**
: The password used to authenticate to your database.

**Limit type**
: That syntax the database use to return a subset of all matching rows.
: - MySQL, H2 and PostgreSQL use ```SELECT * FROM table LIMIT 10```
: - FirebirdSQL use ```SELECT FIRST 10 * FROM table```
: - DB2 use ```SELECT * FROM table FETCH FIRST 10 ROWS ONLY```

DroiD64 has been tested with MySQL, PostgreSQL, H2 and FirebirdSQL, but chances are good other databases work too.
If you manage to use DroiD64 with some other database, please mail me the details and this manual will be updated.

### 5.1 Searching

Once the database setup is done in DroiD64, the **Search** top menu is available.

Search
: Opens a search dialog

Scan for disk images
: Opens a directory dialog asking for a folder, which to start search recursively for disk images files which are supported by DroiD64. It can take a while if there are many files and folders to scan.

Sync database and files
: Check all disk image files in database and see if they still exists on your file system. Remove entries from database which no longer exists on file system.


### 5.2 MySQL


| Setting             | Example value                       |
| :------------------ | :---------------------------------- |
| JDBC driver class:  | com.mysql.cj.jdbc.Driver            |
| Connection URL:     | ```jdbc:mysql://localhost:3306/droid64``` |
| User:               | droid64                             |
| Password:           | uridium                             |
| Limit type:         | LIMIT                               |


Download the MySQL Connector/J JDBC driver from [https://dev.mysql.com/downloads/connector/j/](https://dev.mysql.com/downloads/connector/j/)
and add its jar file to the java class path.

### 5.3 PostgreSQL 

| Setting             | Example value                       |
| :------------------ | :---------------------------------- |
| JDBC driver class:  | org.postgresql.Driver |
| Connection URL:     | ```jdbc:postgresql://localhost:5432/droid64``` |
| User:               | droid64 |
| Password:           | uridium |
| Limit type:         | LIMIT |

### 5.4 H2 

H2 is included with DroiD64, and keeps the database in a file, so no database server is needed.
Select **Use database** in the database settings, press the **Local H2 database...** button and choose where to save the database file.
The button is disabled while **Use database** is not selected.
The dialog starts with ```droid64.mv.db``` in the current folder of DroiD64, or with the database in the connection URL, if it already is an H2 file database.
H2 database files end with ```.mv.db```, which is added to the name if it is missing.
The button fills in the settings below, makes the database file and its tables, and shows in the status field whether it worked.
If the database file already exists, DroiD64 asks whether to overwrite it, which deletes everything in it, or to cancel creating the H2 database, which leaves the settings as they were.
Press OK to save the settings.

| Setting             | Value set by the button             |
| :------------------ | :---------------------------------- |
| JDBC driver class:  | org.h2.Driver |
| Connection URL:     | ```jdbc:h2:file:/chosen/folder/name;INIT=RUNSCRIPT FROM 'classpath:/droid64/db/setup_h2.sql'``` |
| User:               | droid64 |
| Password:           | (none) |
| Limit type:         | LIMIT |

The connection URL has the path of the database file without ```.mv.db```, which H2 adds itself.
The script in the connection URL makes the tables when they are missing, every time the database is opened.

### 5.5 Firebird SQL

| Setting             | Example value                       |
| :------------------ | :---------------------------------- |
| JDBC driver class:  | org.firebirdsql.jdbc.FBDriver |
| Connection URL:     | ```jdbc:firebirdsql://localhost:3050//var/lib/firebird/data/droid64?encoding=ISO8859_1``` |
| User:               | droid64 |
| Password:           | uridium |
| Limit type:         | FIRST |

In Firebird SQL version 3, you probably need to edit your ```firebird.conf``` file and set "WireCrypt = Enabled".

## 6. DroiD64 settings

The configuration file (```.droiD64.cfg```) is usually stored in the user's home directory, which differs depending on operating system.
If it is missing, it will be recreated using defaults.

### 6.1 GUI

**Confirm Overwrite**
: If checked, DroiD64 asks before a copy overwrites a file with the same name. If not, the file is overwritten.

**Confirm Exit**
: If checked, DroiD64 will ask for confirmation before closing the application.

**Look &amp; feel**
: Choose between different Java look &amp; feels.

**Disk Image Grid distance**
: Size of the rows in the file browser when an image is opened.

**Local Files Grid distance**
: Size of the rows in the file browser when browsing the file system.

**Disk Image Font size**
: Height of font used in file browser when an image is opened.

**Local Files Font size**
: Height of the font used when browsing the file system.

**Window size and location**
: The default position and size of the DroiD64 main window.

**System font**
: Choose a TrueType font to use is file listing when browsing the file system. Check the check box to reset to the default font.

**Commodore font**
: Choose a TrueType font to use when listing disk images. Check the check box to use the default bundled DroiD64 font.

**Console font**
: Choose a TrueType font to use in the console. Check the check box to reset to the default font.

**Amiga font**
: Choose a TrueType font to use when listing Amiga (ADF) and MS-DOS disk images. Check the check box to use the default monospaced font. No Amiga font comes with DroiD64, but Topaz fonts with a free license can be downloaded, like the ones at https://github.com/rewtnull/amigafonts.

### 6.2 Files

**Left default image dir**
: The path which will be opened in the left file browser when DroiD64 is started.

**Right default image dir**
: The path which will be opened in the right file browser when DroiD64 is started.

**Extension removal**
: Files whose name ends with any of the extensions in this comma separated list will have the file extension removed from its name when copied to a disk image.

**_ImageType_ file extensions**
: Semicolon separated lists of file extensions used to identify disk image files. RDSK (Amiga hard disk) images are .rdsk and .hdf files by default. An Amiga image is opened by what it holds: one which starts with a rigid disk block is a hard disk with partitions, also when it is named .adf, and one without is an ADF image, also when it is named .hdf.


### 6.3 Colors

This setting page is used to configure the colors and color theme used in DroiD64.

### 6.4 Database

The settings for database connectivity. See the [Database section](#5-databases) in this document for more details.

### 6.5 Plugins

Configure the plugin buttons. See section 3 in this document for more details.
There is one sub tab for each of the plugin configurations available.

## 7. Bookmarks

Bookmarks are used to get quick access to your favorite locations and disk images. They are available under to Bookmarks top menu.
Selecting *Add bookmark* adds a bookmark to the currently active disk panel.
If a file is selected in the disk panel, the file will be selected when the bookmark is opened.
A bookmark can have the properties below. Some properties are not available for all types of bookmarks.

**Name**
: The name of the bookmark, which is what is shown in the Bookmarks menu.

**Type**
: The type of bookmark which is one of *DISKIMAGE*, *DIRECTORY*, *SEPARATOR*, *FOLDER*.

**Created**
: The date when the bookmark was added.

**Plugin**
: A plugin which will be executed when the bookmark is opened.

**Selected file**
: The file which will be selected when the bookmark is opened.
: Please note, what is actually stored is the row number of the selected file, so if you rearrange the contents on a disk image, you need to update the bookmark too. This feature is intended for quick starting your favorite game, which you normally don't modify very often.

**Plugin arguments**
: Arguments passed to the plugin using the {ExtArguments} variable. This makes it possible to customize a plugin for the bookmarks. E.g. setting joystick, addons etc, in your emulator.

**Notes**
: Text that is shown in a non modal dialog when the plugin is started. This can be used to show cheat codes, hints and such things when starting a game in an emulator.
