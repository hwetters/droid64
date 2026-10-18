package droid64.gui;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import droid64.api.Comparison;
import droid64.api.ListEntry;
import droid64.api.Listing;

/**<pre style='font-family:sans-serif;'>
 * Created on 17.10.2026
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2026 Henrik Wetterstrom
 *
 *   This program is free software; you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation; either version 2 of the License, or
 *   (at your option) any later version.
 *
 *   This program is distributed in the hope that it will be useful,
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *   GNU General Public License for more details.
 *
 *   You should have received a copy of the GNU General Public License
 *   along with this program; if not, write to the Free Software
 *   Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 *
 *   http://droid64.sourceforge.net
 *
 * @author henrik
 * </pre>
 *
 * Shows a comparison of two entries, like two disk images, two archives or two files: whether they are of the same
 * type and identical, and a row for each entry which only one of them has, or which both have but which differ.
 */
public class ComparePanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final String[] COLUMNS = { "Entry", "Difference", "Left", "Right" };
	/** The widest text of each column, by which they are as wide as their font needs */
	private static final String[] SAMPLES = { "MMMMMMMMMMMMMMMMMMMMMMMMMMMMMM", "Only on the right", "DIR 1234567 D64 0123abcd", "DIR 1234567 D64 0123abcd" };
	private static final int VISIBLE_ROWS = 15;
	/** The row of the two entries themselves, when they aren't containers */
	private static final String ENTRY_ITSELF = "";

	private final DefaultTableModel model = new DefaultTableModel(COLUMNS, 0) {
		private static final long serialVersionUID = 1L;

		@Override
		public boolean isCellEditable(int row, int column) {
			return false;
		}
	};
	private final JTable table = new JTable(model);
	private final JLabel verdict = new JLabel();

	/** @param comparison the comparison to show */
	public ComparePanel(Comparison comparison) {
		setLayout(new GridBagLayout());
		var gbc = new GridBagConstraints();
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(2, 2, 2, 2);
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, this, new JLabel("Left:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, this, new JLabel(describe(comparison.getLeft())));
		GuiHelper.addToGridBag(0, 1, 0.0, 0.0, 1, gbc, this, new JLabel("Right:"));
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, this, new JLabel(describe(comparison.getRight())));
		GuiHelper.addToGridBag(0, 2, 1.0, 0.0, 2, gbc, this, verdict);
		gbc.fill = GridBagConstraints.BOTH;
		var scrollPane = new JScrollPane(table);
		GuiHelper.addToGridBag(0, 3, 1.0, 1.0, 2, gbc, this, scrollPane);

		var rows = getRows(comparison);
		rows.forEach(model::addRow);
		verdict.setText(getVerdict(comparison, rows.size()));
		table.getTableHeader().setReorderingAllowed(false);
		table.setAutoCreateRowSorter(true);
		sizeTable(scrollPane);
		addHierarchyListener(e -> GuiHelper.hierarchyListenerResizer(SwingUtilities.getWindowAncestor(this)));
	}

	/** @return a side: its name, path in it and type, like games.zip/disks/a.d64 (D64) */
	private static String describe(Listing side) {
		var path = side.getPath().isEmpty() ? side.getName() : side.getName() + '/' + side.getPath();
		return path + " (" + side.getType() + ')';
	}

	/** @return identical, or how they differ: in their types, and in how many entries */
	static String getVerdict(Comparison comparison, int differences) {
		if (comparison.isIdentical()) {
			return "They are identical.";
		}
		var text = new StringBuilder();
		if (!comparison.isSameType()) {
			text.append("They are of different types, ").append(comparison.getLeft().getType()).append(" and ")
					.append(comparison.getRight().getType()).append(differences > 0 ? ", and " : ".");
		} else {
			text.append("They are of the same type, ").append(comparison.getLeft().getType()).append(", but ");
		}
		if (differences > 0) {
			text.append(differences == 1 ? "1 entry differs." : differences + " entries differ.");
		}
		return text.toString();
	}

	/** @return a row for each entry only on one side, and each entry on both sides which differs, by their paths */
	static List<Object[]> getRows(Comparison comparison) {
		var rows = new ArrayList<Object[]>();
		for (var path : comparison.getDifferent()) {
			var reasons = comparison.getReasons(path).stream().map(ComparePanel::getReasonText).reduce((a, b) -> a + ", " + b).orElse("");
			rows.add(new Object[] { ENTRY_ITSELF.equals(path) ? "(the entries)" : path, reasons,
					describe(comparison.getLeftEntry(path)), describe(comparison.getRightEntry(path)) });
		}
		for (var path : comparison.getOnlyLeft()) {
			rows.add(new Object[] { path, "Only on the left", describe(comparison.getLeftEntry(path)), "" });
		}
		for (var path : comparison.getOnlyRight()) {
			rows.add(new Object[] { path, "Only on the right", "", describe(comparison.getRightEntry(path)) });
		}
		// By their paths, so the entries of a directory are together
		rows.sort(java.util.Comparator.comparing(row -> (String) row[0]));
		return rows;
	}

	/** @return what a reason of the comparison means */
	static String getReasonText(String reason) {
		switch (reason) {
		case "md5sum":
			return "Content";
		case "type":
			return "Type";
		case "container":
			return "File and container";
		case "contenttype":
			return "Kind of container";
		default:
			return reason;
		}
	}

	/** @return an entry: its type, its size and the start of its checksum, or what a container holds */
	private static String describe(ListEntry entry) {
		if (entry == null) {
			return "";
		}
		var text = new StringBuilder(entry.getType() != null ? entry.getType() : "");
		if (entry.getSize() != null) {
			text.append(' ').append(entry.getSize());
		}
		// What a container is, like D64 for an image in an archive, unless its type says it, like DIR
		if (entry.getContentType() != null && !entry.getContentType().equals(entry.getType())) {
			text.append(' ').append(entry.getContentType());
		}
		var md5 = entry.getMd5sum();
		if (md5 != null && md5.length() >= 8) {
			text.append(' ').append(md5, 0, 8);
		}
		return text.toString().trim();
	}

	/** The columns as wide as their texts need in the font, and a few rows high, which the settings decide. */
	private void sizeTable(JScrollPane scrollPane) {
		var metrics = table.getFontMetrics(table.getFont());
		var header = table.getTableHeader();
		var headerMetrics = header.getFontMetrics(header.getFont());
		int padding = metrics.stringWidth("  ");
		int width = 0;
		for (int i = 0; i < COLUMNS.length; i++) {
			int column = Math.max(metrics.stringWidth(SAMPLES[i]), headerMetrics.stringWidth(COLUMNS[i])) + padding;
			table.getColumnModel().getColumn(i).setPreferredWidth(column);
			width += column;
		}
		int rowHeight = Math.max(table.getRowHeight(), metrics.getHeight() + table.getRowMargin());
		table.setRowHeight(rowHeight);
		table.setPreferredScrollableViewportSize(new Dimension(width, VISIBLE_ROWS * rowHeight));
		scrollPane.setMinimumSize(new Dimension(width / 2, 3 * rowHeight));
	}

	/** @return the rows which are shown, for tests */
	int getRowCount() {
		return model.getRowCount();
	}

	/** @return the text which says how they compare */
	String getVerdict() {
		return verdict.getText();
	}

	/** @return a cell, for tests */
	Object getValueAt(int row, int column) {
		return model.getValueAt(row, column);
	}
}
