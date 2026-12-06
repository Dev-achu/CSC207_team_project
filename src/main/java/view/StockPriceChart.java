package view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.Path2D;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.swing.JPanel;
import view.common.AppStyle;

/** Draws daily closing prices in trading-session order with interactive hover inspection. */
final class StockPriceChart extends JPanel {
  private static final Color LINE_COLOUR = new Color(16, 91, 153);
  private static final Color AREA_FILL = new Color(37, 99, 235, 22);
  private static final int LEFT = 78;
  private static final int TOP = 34;
  private static final int RIGHT_PAD = 24;
  private static final int BOTTOM_PAD = 32;

  private List<Double> closes = List.of();
  private String firstDate = "";
  private String lastDate = "";
  private int hoveredIndex = -1;

  StockPriceChart() {
    setPreferredSize(new Dimension(660, 260));
    setBackground(AppStyle.CARD);
    getAccessibleContext().setAccessibleName("Daily closing price chart");

    addMouseMotionListener(
        new MouseMotionAdapter() {
          @Override
          public void mouseMoved(MouseEvent e) {
            updateHover(e.getX());
          }
        });
    addMouseListener(
        new MouseAdapter() {
          @Override
          public void mouseExited(MouseEvent e) {
            if (hoveredIndex != -1) {
              hoveredIndex = -1;
              repaint();
            }
          }
        });
  }

  /** Replaces the plotted data and requests a repaint. */
  void setHistory(List<Double> closes, String firstDate, String lastDate) {
    this.closes = closes;
    this.firstDate = firstDate;
    this.lastDate = lastDate;
    this.hoveredIndex = -1;
    repaint();
  }

  private void updateHover(int mouseX) {
    int right = getWidth() - RIGHT_PAD;
    if (closes.isEmpty() || mouseX < LEFT || mouseX > right || right <= LEFT) {
      if (hoveredIndex != -1) {
        hoveredIndex = -1;
        repaint();
      }
      return;
    }
    int steps = Math.max(1, closes.size() - 1);
    double fraction = (double) (mouseX - LEFT) / (right - LEFT);
    int nearest =
        Math.max(0, Math.min(closes.size() - 1, (int) Math.round(fraction * steps)));
    if (nearest != hoveredIndex) {
      hoveredIndex = nearest;
      repaint();
    }
  }

  /**
   * Shows an empty state or scales the plot to the closing prices, with padding for flat series.
   */
  @Override
  protected void paintComponent(Graphics graphics) {
    super.paintComponent(graphics);
    if (getWidth() < 160 || getHeight() < 110) {
      return;
    }

    Graphics2D chart = (Graphics2D) graphics.create();
    try {
      chart.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      chart.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      chart.setFont(AppStyle.SMALL);
      if (closes.isEmpty()) {
        chart.setColor(AppStyle.MUTED);
        String message = "No price history to display";
        int left = (getWidth() - chart.getFontMetrics().stringWidth(message)) / 2;
        chart.drawString(message, left, getHeight() / 2);
        return;
      }
      double rawLow = Collections.min(closes);
      double rawHigh = Collections.max(closes);
      double low = rawLow;
      double high = rawHigh;
      if (high == low) {
        double padding = Math.max(0.01, high * 0.01);
        low -= padding;
        high += padding;
      }

      int right = getWidth() - RIGHT_PAD;
      int bottom = getHeight() - BOTTOM_PAD;
      drawAxes(chart, LEFT, TOP, right, bottom, low, high, rawLow, rawHigh);
      drawPrices(chart, LEFT, TOP, right, bottom, low, high);
      if (hoveredIndex >= 0 && hoveredIndex < closes.size()) {
        drawHoverCallout(chart, LEFT, TOP, right, bottom, low, high);
      }
    } finally {
      chart.dispose();
    }
  }

  /** Draws the date labels, range summary, and price gridlines. */
  private void drawAxes(
      Graphics2D chart,
      int left,
      int top,
      int right,
      int bottom,
      double low,
      double high,
      double rawLow,
      double rawHigh) {
    chart.setColor(AppStyle.MUTED);
    chart.drawString("Daily close", left, 18);

    double start = closes.get(0);
    double end = closes.get(closes.size() - 1);
    String summary;
    if (start > 0 && closes.size() > 1) {
      double pct = (end - start) / start * 100.0;
      summary =
          String.format(
              Locale.ROOT,
              "Low: %,.2f  ·  High: %,.2f  ·  Change: %+.2f%%",
              rawLow,
              rawHigh,
              pct);
    } else {
      summary = String.format(Locale.ROOT, "Low: %,.2f  ·  High: %,.2f", rawLow, rawHigh);
    }
    FontMetrics metrics = chart.getFontMetrics();
    chart.drawString(summary, right - metrics.stringWidth(summary), 18);

    chart.drawString(firstDate, left, bottom + 20);
    if (!lastDate.equals(firstDate)) {
      chart.drawString(lastDate, right - metrics.stringWidth(lastDate), bottom + 20);
    }
    for (int line = 0; line <= 4; line++) {
      int y = top + (bottom - top) * line / 4;
      double value = high - (high - low) * line / 4;
      chart.setColor(new Color(226, 232, 240));
      chart.drawLine(left, y, right, y);
      chart.setColor(AppStyle.MUTED);
      String label = String.format(Locale.ROOT, "%,.2f", value);
      chart.drawString(label, left - 8 - metrics.stringWidth(label), y + 4);
    }
  }

  /** Maps trading sessions and closing prices to a smooth line with a subtle area fill. */
  private void drawPrices(
      Graphics2D chart, int left, int top, int right, int bottom, double low, double high) {
    int steps = Math.max(1, closes.size() - 1);
    Path2D linePath = new Path2D.Double();
    Path2D areaPath = new Path2D.Double();
    for (int index = 0; index < closes.size(); index++) {
      double x = left + (right - left) * ((double) index / steps);
      double fraction = (closes.get(index) - low) / (high - low);
      double y = bottom - fraction * (bottom - top);
      if (index == 0) {
        linePath.moveTo(x, y);
        areaPath.moveTo(x, bottom);
        areaPath.lineTo(x, y);
      } else {
        linePath.lineTo(x, y);
        areaPath.lineTo(x, y);
      }
      if (index == closes.size() - 1) {
        areaPath.lineTo(x, bottom);
        areaPath.closePath();
      }
    }
    if (closes.size() > 1) {
      chart.setColor(AREA_FILL);
      chart.fill(areaPath);
      chart.setColor(LINE_COLOUR);
      chart.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      chart.draw(linePath);
    } else {
      double fraction = (closes.get(0) - low) / (high - low);
      int y = bottom - (int) Math.round(fraction * (bottom - top));
      chart.setColor(LINE_COLOUR);
      chart.fillOval(left - 3, y - 3, 7, 7);
    }
  }

  /** Draws a vertical crosshair, highlighted dot, and price callout for the hovered session. */
  private void drawHoverCallout(
      Graphics2D chart, int left, int top, int right, int bottom, double low, double high) {
    int steps = Math.max(1, closes.size() - 1);
    int x = left + (int) Math.round((right - left) * ((double) hoveredIndex / steps));
    double price = closes.get(hoveredIndex);
    double fraction = (price - low) / (high - low);
    int y = bottom - (int) Math.round(fraction * (bottom - top));

    Stroke prev = chart.getStroke();
    chart.setColor(AppStyle.FIELD_BORDER);
    chart.setStroke(
        new BasicStroke(
            1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {4f, 4f}, 0f));
    chart.drawLine(x, top, x, bottom);
    chart.setStroke(prev);

    chart.setColor(Color.WHITE);
    chart.fillOval(x - 5, y - 5, 10, 10);
    chart.setColor(LINE_COLOUR);
    chart.fillOval(x - 3, y - 3, 6, 6);

    double start = closes.get(0);
    String label =
        start > 0 && closes.size() > 1
            ? String.format(
                Locale.ROOT,
                "Day %d/%d: %,.2f (%+.2f%%)",
                hoveredIndex + 1,
                closes.size(),
                price,
                (price - start) / start * 100.0)
            : String.format(Locale.ROOT, "Close: %,.2f", price);

    FontMetrics fm = chart.getFontMetrics();
    int boxW = fm.stringWidth(label) + 16;
    int boxH = fm.getHeight() + 10;
    int boxX = x + 12 + boxW > right ? x - 12 - boxW : x + 12;
    int boxY = Math.max(top + 2, Math.min(y - boxH / 2, bottom - boxH - 2));

    chart.setColor(AppStyle.TEXT);
    chart.fillRoundRect(boxX, boxY, boxW, boxH, 8, 8);
    chart.setColor(Color.WHITE);
    chart.drawString(label, boxX + 8, boxY + fm.getAscent() + 5);
  }
}
