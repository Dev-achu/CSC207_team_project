package view.performance;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.JPanel;
import view.common.AppStyle;

/**
 * A line chart of cumulative return (in percent) over time for the portfolio, the benchmark and
 * inflation. The lines differ by colour and by style (inflation is dashed), and the final values
 * are also shown as text by the screen, so colour is never the only way to read it.
 */
class ReturnChart extends JPanel {
  static final Color PORTFOLIO_COLOUR = new Color(0x0072B2);
  static final Color BENCHMARK_COLOUR = new Color(0xE69F00);
  static final Color INFLATION_COLOUR = new Color(0x6B7280);

  private static final int LEFT = 56;
  private static final int RIGHT = 16;
  private static final int TOP = 12;
  private static final int BOTTOM = 30;
  private static final int TICKS = 5;

  private List<String> dates = new ArrayList<>();
  private List<Double> portfolio = new ArrayList<>();
  private List<Double> benchmark = new ArrayList<>();
  private List<Double> inflation = new ArrayList<>();
  private int hoveredIndex = -1;

  ReturnChart() {
    setOpaque(false);
    setPreferredSize(new Dimension(640, 260));
    setMinimumSize(new Dimension(320, 180));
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

  private void updateHover(int mouseX) {
    int plotWidth = getWidth() - LEFT - RIGHT;
    if (dates.size() < 2 || plotWidth <= 0 || mouseX < LEFT || mouseX > LEFT + plotWidth) {
      if (hoveredIndex != -1) {
        hoveredIndex = -1;
        repaint();
      }
      return;
    }
    double fraction = (double) (mouseX - LEFT) / plotWidth;
    int nearest =
        Math.max(0, Math.min(dates.size() - 1, (int) Math.round(fraction * (dates.size() - 1))));
    if (nearest != hoveredIndex) {
      hoveredIndex = nearest;
      repaint();
    }
  }

  /**
   * Shows new data. All lists must be the same length.
   *
   * @param newDates the date of each point
   * @param newPortfolio the portfolio's cumulative return at each point, in percent
   * @param newBenchmark the benchmark's cumulative return at each point, in percent
   * @param newInflation cumulative inflation at each point, in percent
   */
  void setData(
      List<String> newDates,
      List<Double> newPortfolio,
      List<Double> newBenchmark,
      List<Double> newInflation) {
    dates = new ArrayList<>(newDates);
    portfolio = new ArrayList<>(newPortfolio);
    benchmark = new ArrayList<>(newBenchmark);
    inflation = new ArrayList<>(newInflation);
    hoveredIndex = -1;
    String description =
        dates.isEmpty()
            ? "No chart data."
            : String.format(
                Locale.CANADA,
                "Cumulative return from %s to %s: portfolio %.2f%%, benchmark %.2f%%, inflation"
                    + " %.2f%%.",
                dates.get(0),
                dates.get(dates.size() - 1),
                last(portfolio),
                last(benchmark),
                last(inflation));
    getAccessibleContext().setAccessibleDescription(description);
    setToolTipText(description);
    repaint();
  }

  /** Removes all data. */
  void clear() {
    setData(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
  }

  @Override
  protected void paintComponent(Graphics g) {
    super.paintComponent(g);
    Graphics2D g2 = (Graphics2D) g.create();
    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g2.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g2.setFont(AppStyle.SMALL);
    FontMetrics metrics = g2.getFontMetrics();

    int plotWidth = getWidth() - LEFT - RIGHT;
    int plotHeight = getHeight() - TOP - BOTTOM;
    if (dates.size() < 2 || plotWidth <= 0 || plotHeight <= 0) {
      g2.setColor(AppStyle.MUTED);
      String text = "No chart data yet.";
      g2.drawString(text, (getWidth() - metrics.stringWidth(text)) / 2, getHeight() / 2);
      g2.dispose();
      return;
    }

    // The y-axis always includes 0 so gains and losses are easy to compare.
    double min = 0;
    double max = 0;
    for (List<Double> series : List.of(portfolio, benchmark, inflation)) {
      for (double value : series) {
        if (Double.isFinite(value)) {
          min = Math.min(min, value);
          max = Math.max(max, value);
        }
      }
    }
    double step = niceStep((max - min) / TICKS);
    min = Math.floor(min / step) * step;
    max = Math.ceil(max / step) * step;
    if (max - min < step) {
      max = min + step;
    }

    // Horizontal grid lines with percent labels.
    for (double value = min; value <= max + step / 2; value += step) {
      int y = toY(value, min, max, plotHeight);
      double displayValue = Math.abs(value) < 1e-9 ? 0.0 : value;
      g2.setColor(Math.abs(value) < step / 2 ? AppStyle.FIELD_BORDER : AppStyle.CARD_BORDER);
      g2.drawLine(LEFT, y, LEFT + plotWidth, y);
      String label;
      if (step < 0.1) {
        label = String.format(Locale.CANADA, "%.2f%%", displayValue);
      } else if (step < 1) {
        label = String.format(Locale.CANADA, "%.1f%%", displayValue);
      } else {
        label = String.format(Locale.CANADA, "%.0f%%", displayValue);
      }
      g2.setColor(AppStyle.MUTED);
      g2.drawString(label, LEFT - 8 - metrics.stringWidth(label), y + metrics.getAscent() / 2 - 1);
    }

    // Date labels: first and last point (plus middle when there are at least 3 points).
    int[] labelled =
        dates.size() == 2 ? new int[] {0, 1} : new int[] {0, dates.size() / 2, dates.size() - 1};
    for (int index : labelled) {
      String label = dates.get(index);
      int x = toX(index, plotWidth);
      int textX =
          Math.max(
              LEFT,
              Math.min(
                  x - metrics.stringWidth(label) / 2,
                  LEFT + plotWidth - metrics.stringWidth(label)));
      g2.drawString(label, textX, TOP + plotHeight + metrics.getAscent() + 8);
    }

    Stroke solid = new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    Stroke dashed =
        new BasicStroke(
            2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[] {6f, 5f}, 0f);
    drawLine(g2, inflation, INFLATION_COLOUR, dashed, min, max, plotWidth, plotHeight);
    drawLine(g2, benchmark, BENCHMARK_COLOUR, solid, min, max, plotWidth, plotHeight);
    drawLine(g2, portfolio, PORTFOLIO_COLOUR, solid, min, max, plotWidth, plotHeight);
    if (hoveredIndex >= 0 && hoveredIndex < dates.size()) {
      drawHoverCallout(g2, min, max, plotWidth, plotHeight);
    }
    g2.dispose();
  }

  private void drawHoverCallout(
      Graphics2D g2, double min, double max, int plotWidth, int plotHeight) {
    int x = toX(hoveredIndex, plotWidth);
    Stroke prev = g2.getStroke();
    g2.setColor(AppStyle.FIELD_BORDER);
    g2.setStroke(
        new BasicStroke(
            1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {4f, 4f}, 0f));
    g2.drawLine(x, TOP, x, TOP + plotHeight);
    g2.setStroke(prev);

    drawHoverDot(g2, x, inflation, INFLATION_COLOUR, min, max, plotHeight);
    drawHoverDot(g2, x, benchmark, BENCHMARK_COLOUR, min, max, plotHeight);
    drawHoverDot(g2, x, portfolio, PORTFOLIO_COLOUR, min, max, plotHeight);

    String[] lines = {
      dates.get(hoveredIndex),
      "Portfolio: " + formatHoverValue(portfolio, hoveredIndex),
      "Benchmark: " + formatHoverValue(benchmark, hoveredIndex),
      "Inflation: " + formatHoverValue(inflation, hoveredIndex)
    };
    FontMetrics fm = g2.getFontMetrics();
    int maxW = 0;
    for (String line : lines) {
      maxW = Math.max(maxW, fm.stringWidth(line));
    }
    int lineH = fm.getHeight();
    int boxW = maxW + 16;
    int boxH = lineH * lines.length + 12;
    int boxX = x + 12 + boxW > LEFT + plotWidth ? x - 12 - boxW : x + 12;
    int boxY = TOP + 6;

    g2.setColor(AppStyle.TEXT);
    g2.fillRoundRect(boxX, boxY, boxW, boxH, 8, 8);
    g2.setColor(Color.WHITE);
    for (int i = 0; i < lines.length; i++) {
      g2.drawString(lines[i], boxX + 8, boxY + 6 + fm.getAscent() + i * lineH);
    }
  }

  private void drawHoverDot(
      Graphics2D g2,
      int x,
      List<Double> series,
      Color colour,
      double min,
      double max,
      int plotHeight) {
    if (hoveredIndex >= series.size()) {
      return;
    }
    double value = series.get(hoveredIndex);
    if (!Double.isFinite(value)) {
      return;
    }
    int y = toY(value, min, max, plotHeight);
    g2.setColor(Color.WHITE);
    g2.fillOval(x - 5, y - 5, 10, 10);
    g2.setColor(colour);
    g2.fillOval(x - 3, y - 3, 6, 6);
  }

  private static String formatHoverValue(List<Double> series, int index) {
    if (index >= series.size() || !Double.isFinite(series.get(index))) {
      return "-";
    }
    return String.format(Locale.CANADA, "%+.2f%%", series.get(index));
  }

  private void drawLine(
      Graphics2D g2,
      List<Double> series,
      Color colour,
      Stroke stroke,
      double min,
      double max,
      int plotWidth,
      int plotHeight) {
    Path2D path = new Path2D.Double();
    for (int i = 0; i < series.size(); i++) {
      double x = toX(i, plotWidth);
      double y = toY(series.get(i), min, max, plotHeight);
      if (i == 0) {
        path.moveTo(x, y);
      } else {
        path.lineTo(x, y);
      }
    }
    g2.setColor(colour);
    g2.setStroke(stroke);
    g2.draw(path);
  }

  private int toX(int index, int plotWidth) {
    return LEFT + (int) Math.round((double) index / (dates.size() - 1) * plotWidth);
  }

  private static int toY(double value, double min, double max, int plotHeight) {
    return TOP + (int) Math.round((max - value) / (max - min) * plotHeight);
  }

  /** Rounds a raw step up to 1, 2 or 5 times a power of ten, so axis labels are tidy. */
  private static double niceStep(double raw) {
    if (raw <= 0) {
      return 1;
    }
    double power = Math.pow(10, Math.floor(Math.log10(raw)));
    double fraction = raw / power;
    if (fraction <= 1) {
      return power;
    }
    if (fraction <= 2) {
      return 2 * power;
    }
    if (fraction <= 5) {
      return 5 * power;
    }
    return 10 * power;
  }

  private static double last(List<Double> values) {
    return values.isEmpty() ? 0 : values.get(values.size() - 1);
  }
}
