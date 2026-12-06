package view.common;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;

/**
 * A rounded button that looks the same on every operating system. A primary button is filled blue;
 * a secondary one is white with a blue outline.
 */
public class StyledButton extends JButton {
  private static final int ARC = 10;
  private boolean primary;

  /**
   * Creates a button.
   *
   * @param text the button's label
   * @param primary true for a filled blue button, false for an outlined one
   */
  public StyledButton(String text, boolean primary) {
    super(text);
    this.primary = primary;
    setFont(AppStyle.BASE.deriveFont(Font.BOLD));
    setForeground(primary ? Color.WHITE : AppStyle.ACCENT);
    setContentAreaFilled(false);
    setFocusPainted(false);
    setBorderPainted(false);
    setOpaque(false);
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
  }

  /**
   * Switches between the filled and the outlined look, e.g. to mark the selected one of two toggle
   * buttons.
   *
   * @param primary true for the filled blue look
   */
  public void setPrimary(boolean primary) {
    this.primary = primary;
    setEnabled(isEnabled());
  }

  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    if (enabled) {
      setForeground(primary ? Color.WHITE : AppStyle.ACCENT);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    } else {
      setForeground(AppStyle.DISABLED_TEXT);
      setCursor(Cursor.getDefaultCursor());
    }
    repaint();
  }

  @Override
  protected void paintComponent(Graphics g) {
    Graphics2D g2 = (Graphics2D) g.create();
    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    boolean enabled = isEnabled();
    boolean pressed = getModel().isPressed();
    boolean hovered = getModel().isRollover();
    if (primary) {
      if (!enabled) {
        g2.setColor(AppStyle.DISABLED_BACKGROUND);
      } else if (pressed) {
        g2.setColor(AppStyle.ACCENT_DARK);
      } else if (hovered) {
        g2.setColor(AppStyle.ACCENT_HOVER);
      } else {
        g2.setColor(AppStyle.ACCENT);
      }
      g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
    } else {
      if (!enabled) {
        g2.setColor(Color.WHITE);
      } else if (pressed) {
        g2.setColor(new Color(0xE3ECFD));
      } else if (hovered) {
        g2.setColor(new Color(0xF3F6FD));
      } else {
        g2.setColor(Color.WHITE);
      }
      g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
      g2.setColor(enabled ? AppStyle.ACCENT : AppStyle.CARD_BORDER);
      g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
    }
    if (enabled && isFocusOwner()) {
      g2.setColor(primary ? new Color(0x93C5FD) : AppStyle.ACCENT_DARK);
      g2.setStroke(new BasicStroke(2f));
      g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, ARC, ARC);
    }
    g2.dispose();
    super.paintComponent(g);
  }
}
