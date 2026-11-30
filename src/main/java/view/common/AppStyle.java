package view.common;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;

/**
 * Colours, fonts and borders shared by every screen, so the whole app looks
 * consistent and the look can be changed in one place.
 */
public final class AppStyle {
    public static final Color PAGE = new Color(0xF3F5F9);
    public static final Color CARD = Color.WHITE;
    public static final Color CARD_BORDER = new Color(0xE1E5EC);
    public static final Color TEXT = new Color(0x1F2937);
    public static final Color MUTED = new Color(0x6B7280);
    public static final Color ACCENT = new Color(0x2563EB);
    public static final Color ACCENT_DARK = new Color(0x1D4ED8);
    public static final Color FIELD_BORDER = new Color(0xCBD2DC);
    public static final Color TABLE_STRIPE = new Color(0xF8FAFC);
    public static final Color TABLE_HEADER = new Color(0xF1F4F8);

    public static final Color ERROR_TEXT = new Color(0x9B1C1C);
    public static final Color ERROR_BACKGROUND = new Color(0xFDECEC);
    public static final Color SUCCESS_TEXT = new Color(0x166534);
    public static final Color SUCCESS_BACKGROUND = new Color(0xE7F6EC);
    public static final Color WARNING_TEXT = new Color(0x7A4A00);
    public static final Color WARNING_BACKGROUND = new Color(0xFFF4E0);

    public static final Font BASE = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font SMALL = BASE.deriveFont(12f);
    public static final Font SMALL_BOLD = SMALL.deriveFont(Font.BOLD);
    public static final Font TITLE = BASE.deriveFont(Font.BOLD, 22f);
    public static final Font CARD_TITLE = BASE.deriveFont(Font.BOLD, 15f);
    public static final Font BIG_NUMBER = BASE.deriveFont(Font.BOLD, 30f);

    private AppStyle() {
    }

    /**
     * Returns the colour for an asset class. The palette (Okabe-Ito) stays
     * distinguishable for colour-blind users; every colour is also labelled
     * with text, so colour is never the only way to tell them apart.
     */
    public static Color colourFor(String assetClass) {
        switch (assetClass) {
            case "STOCK":
                return new Color(0x0072B2);
            case "BOND":
                return new Color(0xE69F00);
            case "COMMODITY":
                return new Color(0x009E73);
            case "CASH":
                return new Color(0x8D99AE);
            default:
                return new Color(0xCC79A7);
        }
    }

    /** A small grey caption, used above fields and inside cards. */
    public static JLabel caption(String text) {
        JLabel label = new JLabel(text);
        label.setFont(SMALL_BOLD);
        label.setForeground(MUTED);
        return label;
    }

    /** Height shared by text fields and drop-downs so the form lines up. */
    public static final int FIELD_HEIGHT = 34;

    /** Gives a text field or drop-down a light outline, inner padding and a common height. */
    public static void styleField(JComponent field) {
        field.setFont(BASE);
        field.setBackground(Color.WHITE);
        Border outline = BorderFactory.createLineBorder(FIELD_BORDER, 1, true);
        if (field instanceof JComboBox) {
            field.setBorder(outline);
            ((JComboBox<?>) field).setRenderer(new PaddedComboRenderer());
        } else {
            field.setBorder(BorderFactory.createCompoundBorder(outline,
                    BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        }
        Dimension size = field.getPreferredSize();
        field.setPreferredSize(new Dimension(size.width, FIELD_HEIGHT));
        field.setMinimumSize(new Dimension(40, FIELD_HEIGHT));
    }

    /** Adds left padding to drop-down items so they line up with text fields. */
    private static final class PaddedComboRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
            return label;
        }
    }
}
