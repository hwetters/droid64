# DroiD64 release notes

## Version ${project.version}

- *To be defined.*

## Version 0.98

- **Amiga disks (ADF)**
  - ADF images are read and written, DOS0 to DOS7: OFS and FFS, also in international mode, with a directory cache (DOS4 and DOS5), whose cache blocks are kept up to date, and with long names (DOS6 and DOS7) of up to 107 characters, which AmigaOS 3.2 reads. Comments which don't fit after a long name are kept in comment blocks.
  - Files are copied to them, renamed and deleted, directories made and deleted, and the disk renamed. New 880 kB ADF disks can be created with any of these file systems.
  - Directories are browsed, shown with Amiga colors, and with a monospaced font or a Topaz font chosen in the settings. The disk ID shows the file system type (DOS0 to DOS7).
  - The Attr column shows the protection bits of files. Directories have Dir as their size.
  - The Rename File dialog shows the comment and protection bits of an Amiga file or directory, which can be changed.
  - Files and directories copied between Amiga disks keep their protection bits, dates and comments. Directories are copied with everything in them, to Amiga disks and folders. Amiga files copied to a Commodore disk are saved again.
- **Amiga hard disks (RDSK)**
  - Amiga hard disk images with a rigid disk block show their partitions, with the file system of each. Partitions are opened like directories, read and written.
  - They have the image type RDSK, with the file name extensions .rdsk and .hdf in the settings. An Amiga image which starts with a rigid disk block is opened as a hard disk, whatever its extension, and one without as an ADF image.
  - A partition can be copied or dragged out as an image of its own, like DH0.adf. Partitions of a hard disk are copied into the partitions of the same name on another hard disk.
  - New hard disks can be created, with a table of partitions in the new disk dialog, which are added, changed and removed. Each is formatted with one of the file systems DOS0 to DOS7. Two partitions can't have the same volume name, which AmigaDOS would mix up. Partitions of over 50 MB get bitmap extension blocks.
- **MS-DOS floppy disks (FAT12)**
  - MS-DOS disk images of 720 kB and 1.44 MB are read and written, with the file name extensions .img and .ima, also compressed with gzip.
  - Files are copied to them, renamed and deleted, directories made and deleted, and the disk label changed. New blank disks of both sizes can be created.
  - Directories are browsed, with long file names, and shown with the colors of CP/M disks. A short name like LONGFI~1.TXT is made for a long name, for DOS.
  - Files from Commodore disks get their file type as an extension, like game.prg, and only their data is copied.
  - Validation finds chains of clusters which loop, leave the disk, are shared or are too short. A disk without a valid boot sector is read with the normal layout of its size.
- **Commodore disk images**
  - **GEOS**
    - GEOS files are copied between disk images with their info block, and VLIR files with their records.
    - GEOS files are written to folders as Convert files (.cvt), and Convert files are saved in disk images as the GEOS files in them.
    - Validation knows GEOS info blocks and VLIR records.
    - Fixed the minute of the date of GEOS files being lost when they are copied.
  - **REL**
    - REL files are copied between disk images with new side sectors, with a super side sector on D81, D82, D88 and D90.
    - REL files are written to folders as PC64 files (.r00), which keep the record length, and .r00 files are saved in disk images with their record length.
    - A REL file from a folder or an archive, without the record length of a .r00 file, asks for its record length, with a guess, and is saved with side sectors.
    - Validation knows REL side sectors.
  - PC64 files (.p00, .s00, .u00, .r00) are saved in disk images with their Commodore names.
  - D81 partitions are copied to another D81 with their directory, files and BAM, moved to free tracks when needed.
  - Validation knows D81 partitions, and directory art is not a file.
  - New disk images get the DOS type in the disk ID, like 01 2A.
  - Renamed file names are written as PETSCII, also with graphic characters. A renamed disk name keeps the PETSCII codes of the characters which are not changed.
  - A file which doesn't fit on the disk leaves the image as it was.
  - A D81 partition saved as an image of its own keeps its REL and GEOS files.
  - Damaged images whose files or directory loop no longer hang when files are deleted or added.
  - Fixed large files on GEOS formatted disks failing to save when they reached the tracks below the directory.
  - Fixed D81 partitions ending on track 39 not being found when the image is read again, and entries which are too small to be partitions being listed as ones.
  - Fixed empty sequential GEOS files in Convert files (.cvt) being saved as plain files.
  - Fixed file names with the left arrow ($5F) showing the bar $A4, which a rename wrote back, and pi ($FF) showing a checkerboard.
  - Fixed disk names showing pi ($FF) and graphic characters ($C0-$FF) as other characters.
  - Fixed D64 directories ending with a 00 00 link showing no files.
  - Fixed reading files whose last block has a byte count of 0.
  - Fixed an empty block after files which fill their last block exactly (a multiple of 254 bytes).
  - Fixed the number of blocks of new files in the directory, like 0 for a file of 1 or 2 bytes.
  - Fixed the DOS type of new D80 and D82 images (2C).
- **CP/M disks**
  - CP/M disks (D64, D71 and D81) can be written: files are copied to them with CP/M names, renamed and deleted.
  - New CP/M D71 and D81 images are formatted for CP/M.
  - Fixed CP/M files whose directory entries are not next to each other being shown as several files, and CP/M files without an extension being shown with a dot.
  - Fixed a phantom file in new CP/M D64 images.
- **T64 tapes**
  - T64 images show the name of the tape, instead of the signature of the file, and renaming the tape writes the name as PETSCII.
  - Read files with faulty end addresses, like $C3C6 from CONV64.
  - Fixed files missing their last two bytes, and wrong end addresses when adding files.
  - Fixed the first file being damaged when adding more files.
- **Archives**
  - Zip, Rar, Lha and Lzx (Amiga) archives are browsed like folders, with their folders, and the archives and disk images within them. Rar versions 4 and 5, also with a password. Lha archives with the .lzh extension are opened too.
  - Archives within disk images are opened, like Lha files on ADF images.
  - Fixed compressed disk images (like .d64.gz) within archives.
  - A Rar password which doesn't work is no longer remembered until the program is restarted.
  - Files in archives are read up to a limit of 512 MB, so a small archive with a huge file can't fill the memory.
  - Fixed zip files whose names aren't UTF-8, like Latin-1 names from Amiga, failing with "invalid CEN header (bad entry name or comment)".
- **FTP servers**
  - Browse FTP servers by entering an ftp:// URL in the path field.
  - Open disk images and archives on FTP servers, and copy files from them.
  - Files on FTP servers can be dragged to the desktop or a file manager.
  - Slow FTP transfers show their progress and can be cancelled.
  - A download from a server which stops sending ends after 30 seconds.
- **Copying and dragging**
  - Drag files out of disk images and archives to the desktop or a file manager. Folders in archives are dragged with their files.
  - Drag files from one panel to the other to copy them. A disk image is not copied into a disk image.
  - Copying asks before overwriting a file with the same name in the other panel: overwrite, skip or cancel, also for all the files. The Confirm Overwrite setting turns the question off. Copying a file onto itself fails, instead of emptying it.
  - The panel which files are copied from stays active after the copy, instead of the panel they are copied to.
- **Viewers**
  - IFF ILBM images are shown.
  - Fixed IFF images whose color map isn't a whole number of colors failing to be shown.
  - Image viewer: the mouse wheel zooms around the mouse pointer, and dragging with a mouse button held moves the image. Enlarged pixels are sharp blocks, like on the C64. A zoom box chooses or types the zoom in percent.
  - Fixed JPEG photos with data after the image, being shown as scrambled pictures. Large photos open zoomed out to fit the screen.
  - Hex view: type in the ASCII column of a block, and the character of the selected byte is highlighted.
  - Hex view: C64 mode shows the bytes as PETSCII, and typed characters are PETSCII like on the C64 keyboard.
  - BASIC view stops at machine code after the program, and hides text like LIST does.
- **User interface**
  - Fixed files of over 2 GB, like virtual machine disks, being listed with a negative size.
  - Open the selected file as a specified image type.
  - The new disk dialog shows only what applies to the selected image type.
  - The Rename File dialog shows what applies to the entry, like the file type of a Commodore file.
  - The Rename Disk button is labeled Rename Disk, not Rename File like the button which renames files.
  - Compare in the file menu compares the two selected entries, one in each panel or two in one: disk images, archives and folders with everything in them, and files by their contents, in a dialog which lists the differences.
  - Copy the console to the clipboard from its popup menu.
  - Plugins can be run on disk images within archives and D81 partitions.
  - Fixed the default command of the VICE 128 plugin (x128).
  - File names stored in the database by earlier versions, with the left arrow or pi, are updated when DroiD64 connects to it.
  - The Local H2 database button in the database settings sets up an H2 database file, with its tables, saved where you choose (droid64.mv.db in the current folder at first). No database server or SQL script is needed. If the database file already exists, it asks whether to overwrite it or cancel.
  - Changing the JDBC driver in the database settings to MySQL, PostgreSQL, H2 or Firebird SQL sets a connection URL and limit type for it, unless the URL already is one for that driver.
  - Fixed reconnecting to a database other than MySQL after its connection was lost.
- **Memory**
  - Files in archives and on FTP servers are checked against the free Java heap before they are read.
  - Large disk images and pictures are checked against the free Java heap. A disk image which doesn't fit says how to start DroiD64 with a larger heap, and a picture is shown with fewer pixels. Disk images are read with less memory.
- **Web service and API**
  - DroiD64 runs in a web browser with CheerpJ, and programs can be run in an emulator page.
  - Web service (droid64-web) to list, read, add, rename and remove files of disk images and archives over HTTP, with GEOS files as .cvt and REL files as .r00. ADF, RDSK and CP/M disks are written too.
  - Partitions of Amiga hard disks are read with the format ADF, and new hard disks are created with the parameter partitions, like DH0:100:FFS:System, DH1:400.
  - add takes overwrite=true to replace a file with the same name. Names which only differ in case are different files, as in CBM DOS.
  - add takes recordlength for a .rel file without a PC64 header, or guesses it, and saves it with side sectors.
  - list takes recursive=true to list everything in an image or archive, with the files of each container in it. The new compare service compares two images or archives, with the entries only in one of them, and those in both which differ by checksum, type or image type.

## Version 0.9

- T64 - Fixed 2 byte short read in T64.
- Keep file names as bytes in CbmFile and store to database.
- D90 (D9060/D9090) support added.
- Removed JAXB dependencies.
- Two optional command line arguments, each argument a file/directory to open in the left/right panel.

## Version 0.5b

- Added ext_removal setting for configuration of extensions to be removed from file names when copying to a disk image.
- Added export of database to XML.
- Bookmarks and bookmark bar
- Java 11 runtime required.
- Improved error handling using dialog with stack trace.
- Catch cyclic sector pointers when reading corrupt disk images.
- Validate by checking REL file side sectors too.
- Fixed sector offset bug with D82 images (Thanks to Steven for reporting it).

## Version 0.17b

- BAM hex viewer editable.
- Exclude regexp for images not to store in database-
- Disassembler LDA ABS,Y bugfix - Thanks to Alberto for reporting it!
- Pressing Home/End scrolls tables and texts to start/end (files, hex view, BAM view, search panel, text view)
- Refactoring of code. Use of enums.

## Version 0.16b

- Added popup menues.
- Create D81 partitions (makedir).
- Moved the settings of the plugins to their own tabbed panel
- HexViewer jump track/sector button.
- HexViewer save data button.
- The hide console has a default configuration setting.
- Support for D88 (C8280) images (Big thanks to Christian for a lot of information and test using real hardware).
- Viewing sectors in BAM viewer with buttons to navigate track and sector.
- More disk panel button (8x4).
- Added makedir button.
- Added MD5 checksum button.
- Added mirror button to open same image/folder as the other file panel.
- Added reload in popup menu
- Allow larger grid and fonts sizes in settings for improved support of higher resolution screens.
- Improved error handling when parsing configuration file.
- Select from available JDBC driver classes in settings dialog.
- Improved GUI dialogs.
- BAM editor allocate/free selected blocks.

## Version 0.15b

- Added setting to choose TrueType fonts file lists.
- Fixed a file data bug in T64 (Thanks to Fredrik Åberg for reporting it)

## Version 0.14b

- Added browse history and back button.
- Bugfix in BAM viewer when clicking invalid blocks.
- C64 font in hex viewer.
- Open same as other pane in current pane.
- Requires Java 8 or higher.

## Version 0.13b

- Added MOS 6510 disassembler mode to hex viewer.
- Added save as text from hex viewer.
- Major code cleanup.
- Keywords as arguments to plugins. See plugin setting tooltips for details.
- MD5 checksum calculation. 
- D67, D80, D82 and T64 write support.
- Plugin setting for forking new thread or not.
- Drag and drop support.
- Save hostname to database, so it can be used when searching.
- Builtin DroiD64 user manual.
- Changes to support H2 and Firebird SQL databases.
- Moved texts to property file to enable locale support later on.
- Navigate file lists with arrow, tab and enter keys.

## Version 0.12b

- D67 (Commodore 2040) support added.
- D80 (Commodore 8050) readonly support added.
- D82 (Commodore 8250) readonly support added.
- LNX archive readonly support added.
- Settings for file extensions.
- Settings bug fix.
- Support browsing zip files.
- Disable buttons for unapplicable functions.
- Reworked plugin settings so arguments can be used.

## Version 0.11b

- Edit BAM mode added.
- Show C64 font when (re-)naming files and disks.
- Printing added (file list, texts, hexdumps, images).
- View texts using C64 font mode.

## Version 0.1b

- Merged buttons panels into one shared set of buttons.
- Refactored settings.
- D81 partition read support.
- Double click file to open hex view or D81 partition.
- Validation of D64, D71 and D81.
- Move disk image files up and down.
- Browse local file system.
- Color settings.
- Change size of console.
- Change look and feel from settings GUI.
- Colors on buttons.
- Save console to file.
- View BASIC V7 (i.e. C128).
- D71 and D81 write support.
- PostgreSQL database support.
- Show SQL for setting up database.
- Many bug fixes.

## Version 0.065b

- D71, D81 and T64 read support.
- CP/M read support (D64, D71, D81).
- Click sector in BAM to see hex dump.
- View text, hexdump and BASIC from files.
- Unload image.
- View Koala images.
- Bug fix for insert prg into D64.
- Merged the two consoles into one shared.
- Clear console menu option.
- Implemented delete files from D64.

## Version 0.05b

- Refactored code.
- New look and feel.
- Gzipped images.
- Database support.
