package view.common;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * A rounded button that looks the same on every operating system.
 * A primary button is filled blue; a secondary one is white with a blue outline.
 */
public class StyledButton extends JButton {
    private static final int ARC = 10;
    private final boolean primary;

    /**
     * Creates a button.
     *
     * @param text    the button's label
     * @param primary true for a filled blue button, false for an outlined one
     */
    public StyledButton(String text, boolean primary) {
        super(text);
        this.primary = primary;
        setFont(AppStyle.BASE.deriveFont(Font.BOLD));
        setForeground(primary ? Color.WHITE : AppStyle.ACCENT);
        setContentAreaFilled(false);
        setFocusPainted(true);
        setBorderPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        boolean pressed = getModel().isPressed() || getModel().isRollover();
        if (primary) {
            g2.setColor(pressed ? AppStyle.ACCENT_DARK : AppStyle.ACCENT);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
        } else {
            g2.setColor(pressed ? new Color(0xEEF3FE) : Color.WHITE);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
            g2.setColor(AppStyle.ACCENT);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
        }
        g2.dispose();
        super.paintComponent(g);
    }
}
