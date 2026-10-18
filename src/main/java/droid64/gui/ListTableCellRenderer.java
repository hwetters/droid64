package droid64.gui;

import java.awt.Color;
import java.awt.Component;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;

import droid64.d64.Utility;

public class ListTableCellRenderer extends DefaultTableCellRenderer {

	private static final long serialVersionUID = 1L;

	private final EntryTableModel model;

	public ListTableCellRenderer(EntryTableModel model) {
		this.model = model;
	}

	@Override
	public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
		super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
		var label = new JLabel(value != null ? value.toString() : Utility.EMPTY);
		label.setOpaque(true);
		label.setFont(table.getFont());
		if (model.getMode() == EntryTableModel.MODE_LOCAL) {
			label.setForeground(getLocalForeground(row));
			label.setBackground(Setting.DIR_LOCAL_BG.getColor());
			if (column == 2) {
				label.setHorizontalAlignment(SwingConstants.RIGHT);
			} else {
				label.setHorizontalAlignment(SwingConstants.LEFT);
			}
		} else if (model.getMode() == EntryTableModel.MODE_ADF) {
			if (column == 2 || column == 3) {
				label.setHorizontalAlignment(SwingConstants.RIGHT);
			} else {
				label.setHorizontalAlignment(SwingConstants.LEFT);				
			}
			label.setForeground(table.getForeground());
			label.setBackground(table.getBackground());
		} else {
			label.setHorizontalAlignment(SwingConstants.LEFT);
			label.setForeground(table.getForeground());
			label.setBackground(table.getBackground());
		}

		if (isSelected) {
			var tmp = label.getForeground();
			label.setForeground(label.getBackground());
			label.setBackground(tmp);
		}

		return label;
	}

	/**
	 * @return the color of a file on the file system: disk images in red, folders in blue
	 */
	private Color getLocalForeground(int row) {
		if (!model.isFile(row)) {
			return Color.BLUE;
		}
		return model.isImageFile(row) ? Color.RED : Setting.DIR_LOCAL_FG.getColor();
	}

}
