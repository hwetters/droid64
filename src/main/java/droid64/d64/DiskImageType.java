package droid64.d64;
import java.util.stream.Stream;

import droid64.gui.StringOutputStream;

public enum DiskImageType implements Comparable<DiskImageType> {
	UNDEFINED(0, "Undefined", "Undefined image", "", "", "1541", 0, true, null),
	D64(1, "D64", "D64 (C1541)", "Normal D64 (C1541 5.25\") image", "2A", "1541", 174848, false, D64.class),
	D71(2, "D71", "D71 (C1571)", "Normal D71 (C1571 5.25\") image", "2A", "1571", 349696, false, D71.class),
	D81(3, "D81", "D81 (C1581)", "Normal D81 (C1581 3.5\") image", "3D", "1581", 819200, false, D81.class),
	T64(4, "T64", "T64 (C1530)", "Normal T64 (tape) image", "", "1530", 0, false, T64.class),
	D64_CPM_C64(5, "D64 CP/M (C64)", "CP/M D64 (C1541)", "CP/M for C64 on D64 (C1541 5.25\") image", "2A", "1541", 174848, true, D64.class),
	D64_CPM_C128(6, "D64 CP/M (C128)", "CP/M D64 (C1541)", "CP/M for C128 on D64 (C1541 5.25\") image", "2A", "1541", 174848, true, D64.class),
	D71_CPM(7, "D71 CP/M", "CP/M D71 (C1571)", "CP/M for C128 on D71 (C1571 5.25\") image", "2A", "1571", 349696, true, D71.class),
	D81_CPM(8, "D81 CP/M", "CP/M D81 (C1581)", "CP/M on D81 (C1581 3.5\") image", "3D", "1581", 819200, true, D81.class),
	D82(9,  "D82", "D82 (C8250)", "Normal D81 (C8250 5.25\") image", "2C", "8250", 1066496, false, D82.class),
	D80(10, "D80", "D80 (C8050)", "Normal D81 (C8050 5.25\") image", "2C", "8050", 533248, false, D80.class),
	D67(11, "D67", "D67 (C2040)", "Normal D81 (C2040 5.25\") image", "2A", "2040", 176640, false, D67.class),
	LNX(12, "LNX", "Lynx", "Normal Lynx archive", "2A", "1541", 0, true, LNX.class),
	D88(13, "D88", "D88 (C8280)", "Normal D88 (C8280 8\") image", "3A", "8280", 1025024, false, D88.class),
	D90_9060(14, "D90_9060", "D90 (C9060)", "Normal D90 (D9060) image", "3A", "9000", D90.D9060_SIZE, false, D90.class),
	D90_9090(15, "D90_9090", "D90 (C9090)", "Normal D90 (D9090) image", "3A", "9000", D90.D9090_SIZE, false, D90.class),
	ADF(16, "ADF", "ADF (Amiga)", "Normal ADF (Amiga) image", "3A", "9000", droid64.d64.ADF.ADF_SIZE, true, ADF.class),
	/** An Amiga hard disk with a rigid disk block, whose partitions are read like ADF images */
	RDSK(17, "RDSK", "RDSK (Amiga hard disk)", "Amiga hard disk image with partitions", "", "", 0, true, ADF.class),
	/** MS-DOS floppy disks. Like Amiga disks, not Commodore DOS disks, but files can be written. */
	FAT12_720K(18, "FAT12_720K", "FAT12 (720 kB)", "MS-DOS 720 kB 3.5\" floppy image", "", "", droid64.d64.FAT12.SIZE_720K, true, FAT12.class),
	FAT12_1440K(19, "FAT12_1440K", "FAT12 (1.44 MB)", "MS-DOS 1.44 MB 3.5\" floppy image", "", "", droid64.d64.FAT12.SIZE_1440K, true, FAT12.class);

	public final int type;
	public final String id;
	public final String longName;
	public final String description;
	public final String dosVersion;
	public final String driveName;
	public final int expectedSize;
	public final boolean readonly;
	public final Class<? extends DiskImage> clazz;

	private DiskImageType(int type, String id, String longName, String description, String dosVersion, String driveName, int expectedSize, boolean readonly, Class<? extends DiskImage> clazz) { // NOSONAR the constants are a table, with a column for each parameter
		this.type = type;
		this.id = id;
		this.longName = longName;
		this.description = description;
		this.dosVersion = dosVersion;
		this.driveName = driveName;
		this.expectedSize = expectedSize;
		this.readonly = readonly;
		this.clazz = clazz;
	}

	public static String[] getNames() {
		return stream().map(dt->dt.id).toArray(String[]::new);
	}

	public static Stream<DiskImageType> stream() {
		return Stream.of(values());
	}
	public boolean isReadonly() {
		return readonly;
	}

	/** @return true for Amiga disks: ADF images, and hard disks with partitions */
	public boolean isAmiga() {
		return this == ADF || this == RDSK;
	}

	/**
	 * @return true for Amiga and MS-DOS disks, whose names keep their case and have no file type, and whose files are
	 * only data: no GEOS or REL files, and sizes in bytes
	 */
	public boolean hasLongNames() {
		return isAmiga() || isFat();
	}

	/** @return true for MS-DOS floppy disks */
	public boolean isFat() {
		return this == FAT12_720K || this == FAT12_1440K;
	}

	/** @return true for the CP/M formats, whose disks are read-only for Commodore DOS, but files can be written */
	public boolean isCpm() {
		return this == D64_CPM_C64 || this == D64_CPM_C128 || this == D71_CPM || this == D81_CPM;
	}

	/**
	 * @return the types a file can be opened as, whatever its name: one for each kind of image. The variant, like
	 * CP/M, D9090 or an Amiga hard disk, is found from the contents.
	 */
	public static java.util.List<DiskImageType> getOpenAsTypes() {
		return java.util.List.of(D64, D67, D71, D80, D81, D82, D88, D90_9060, T64, LNX, ADF, FAT12_720K);
	}

	/** @return the name of the type in the list of types to open a file as */
	public String getOpenAsName() {
		switch (this) {
		case D90_9060:
			return "D90 (C9060, C9090)";
		case ADF:
			return "ADF (Amiga floppy or hard disk)";
		case FAT12_720K:
			return "FAT12 (MS-DOS 720 kB or 1.44 MB)";
		default:
			return longName;
		}
	}

	/** @return true when a new, empty image of this type can be created */
	public boolean isCreatable() {
		return clazz != null && this != LNX;
	}
	
	@Override
	public String toString() {
		return id;
	}

	public static DiskImageType get(int type) {
		return stream().filter(ft -> ft.type == type).findFirst().orElse(UNDEFINED);
	}

	public DiskImage getInstance(StringOutputStream consoleStream) throws CbmException {
		if (clazz == null) {
			throw new CbmException("Unknown class for file format for " + DiskImageType.this.name());
		}
		try {
			return clazz.getConstructor(DiskImageType.class, StringOutputStream.class).newInstance(this, consoleStream);
		} catch (Exception e) {
			throw new CbmException("Failed to create " + id + " instance.", e);
		}
	}

	public DiskImage getInstance(byte[] imageData, StringOutputStream consoleStream) throws CbmException {
		if (clazz == null) {
			throw new CbmException("Unknown instance file format.");
		}
		try {
			return clazz.getConstructor(DiskImageType.class, byte[].class, StringOutputStream.class).newInstance(this, imageData, consoleStream);
		} catch (java.lang.reflect.InvocationTargetException e) {
			if (e.getCause() instanceof CbmException) {
				throw (CbmException) e.getCause();
			}
			throw new CbmException("Failed to create " + id + " instance.", e);
		} catch (Exception e) {
			throw new CbmException("Failed to create " + id + " instance.", e);
		}
	}

	public static DiskImageType get(String name) {
		for (var dt : values()) {
			if (dt.name().equalsIgnoreCase(name)) {
				return dt;
			}
		}
		return UNDEFINED;
	}
}
