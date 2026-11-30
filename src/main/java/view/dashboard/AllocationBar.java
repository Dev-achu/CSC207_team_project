package view.dashboard;

import view.common.AppStyle;

import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A horizontal bar split into one coloured segment per asset class, sized by
 * its share of the portfolio. The same numbers are always shown as text next
 * to the bar, and the bar's accessible description lists them, so screen
 * readers get the information too.
 */
class AllocationBar extends JPanel {
    private static final int HEIGHT = 16;
    private Map<String, Double> percentages = new LinkedHashMap<>();

    AllocationBar() {
        setOpaque(false);
        setPreferredSize(new Dimension(240, HEIGHT));
        setMinimumSize(new Dimension(80, HEIGHT));
    }

    /**
     * Shows a new allocation.
     *
     * @param newPercentages asset class name to its share from 0 to 100
     */
    void setPercentages(Map<String, Double> newPercentages) {
        percentages = new LinkedHashMap<>(newPercentages);
        StringBuilder description = new StringBuilder("Allocation: ");
        if (percentages.isEmpty()) {
            description.append("no holdings");
        }
        for (Map.Entry<String, Double> entry : percentages.entrySet()) {
            description.append(entry.getKey()).append(' ')
                    .append(String.format("%.1f%%", entry.getValue())).append(". ");
        }
        getAccessibleContext().setAccessibleDescription(description.toString().trim());
        setToolTipText(description.toString().trim());
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int width = getWidth();
        int y = (getHeight() - HEIGHT) / 2;
        RoundRectangle2D track = new RoundRectangle2D.Double(0, y, width, HEIGHT, HEIGHT, HEIGHT);

        g2.setColor(AppStyle.CARD_BORDER);
        g2.fill(track);
        g2.setClip(track);

        double x = 0;
        for (Map.Entry<String, Double> entry : percentages.entrySet()) {
            double segment = width * entry.getValue() / 100.0;
            g2.setColor(AppStyle.colourFor(entry.getKey()));
            g2.fillRect((int) Math.round(x), y, (int) Math.ceil(segment), HEIGHT);
            x += segment;
        }
        g2.dispose();
    }
}
