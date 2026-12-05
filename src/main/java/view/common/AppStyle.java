package view.common;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.border.Border;

/**
 * Colours, fonts and borders shared by every screen, so the whole app looks consistent and the look
 * can be changed in one place.
 */
public final class AppStyle {
  public static final Color PAGE = new Color(0xF3F5F9);
  public static final Color CARD = Color.WHITE;
  public static final Color CARD_BORDER = new Color(0xE1E5EC);
  public static final Color TEXT = new Color(0x1F2937);
  public static final Color MUTED = new Color(0x6B7280);
  public static final Color ACCENT = new Color(0x2563EB);
  public static final Color ACCENT_HOVER = new Color(0x1E54D6);
  public static final Color ACCENT_DARK = new Color(0x1D4ED8);
  public static final Color FIELD_BORDER = new Color(0xCBD2DC);
  public static final Color DISABLED_BACKGROUND = new Color(0xE5E7EB);
  public static final Color DISABLED_TEXT = new Color(0x9CA3AF);
  public static final Color CHIP_BACKGROUND = new Color(0xEEF2F7);
  public static final Color CHIP_HOVER = new Color(0xDCE6F7);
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

  private AppStyle() {}

  /**
   * Returns the colour for an asset class. The palette (Okabe-Ito) stays distinguishable for
   * colour-blind users; every colour is also labelled with text, so colour is never the only way to
   * tell them apart.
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
    Border normalOutline = BorderFactory.createLineBorder(FIELD_BORDER, 1, true);
    Border focusedOutline = BorderFactory.createLineBorder(ACCENT, 2, true);
    if (field instanceof JComboBox) {
      field.setBorder(normalOutline);
      ((JComboBox<?>) field).setRenderer(new PaddedComboRenderer());
    } else {
      Border normalBorder =
          BorderFactory.createCompoundBorder(
              normalOutline, BorderFactory.createEmptyBorder(5, 8, 5, 8));
      Border focusedBorder =
          BorderFactory.createCompoundBorder(
              focusedOutline, BorderFactory.createEmptyBorder(4, 7, 4, 7));
      field.setBorder(normalBorder);
      field.addFocusListener(
          new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
              field.setBorder(focusedBorder);
            }

            @Override
            public void focusLost(FocusEvent e) {
              field.setBorder(normalBorder);
            }
          });
    }
    Dimension size = field.getPreferredSize();
    field.setPreferredSize(new Dimension(size.width, FIELD_HEIGHT));
    field.setMinimumSize(new Dimension(40, FIELD_HEIGHT));
  }

  /** Creates a compact pill-shaped button for quick presets and shortcuts. */
  public static JButton chipButton(String text) {
    JButton button =
        new JButton(text) {
          @Override
          protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (!isEnabled()) {
              g2.setColor(DISABLED_BACKGROUND);
            } else if (getModel().isPressed() || getModel().isRollover()) {
              g2.setColor(CHIP_HOVER);
            } else {
              g2.setColor(CHIP_BACKGROUND);
            }
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            if (isFocusOwner()) {
              g2.setColor(ACCENT);
              g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            }
            g2.dispose();
            super.paintComponent(g);
          }
        };
    button.setFont(SMALL_BOLD);
    button.setForeground(ACCENT_DARK);
    button.setContentAreaFilled(false);
    button.setFocusPainted(false);
    button.setBorderPainted(false);
    button.setOpaque(false);
    button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    button.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
    return button;
  }

  /** Adds left padding to drop-down items so they line up with text fields. */
  private static final class PaddedComboRenderer extends DefaultListCellRenderer {
    @Override
    public Component getListCellRendererComponent(
        JList<?> list, Object value, int index, boolean selected, boolean focused) {
      JLabel label =
          (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
      label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
      return label;
    }
  }
}
