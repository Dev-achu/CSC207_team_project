package view.account;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import view.common.AppStyle;
import view.common.CardPanel;

/**
 * The shared layout of the log-in and sign-up screens: a white card centred on the grey page,
 * holding a title, captioned fields, an error banner and two buttons. It only arranges components;
 * the views own them and their behaviour.
 */
final class AccountForm extends JPanel {
  private final JPanel rows = new JPanel(new GridBagLayout());
  private int nextRow;

  /**
   * Creates an empty form.
   *
   * @param title the large heading at the top of the card
   * @param subtitle a short grey line under the heading
   */
  AccountForm(String title, String subtitle) {
    super(new GridBagLayout());
    setBackground(AppStyle.PAGE);
    setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

    rows.setOpaque(false);
    CardPanel card = new CardPanel(new GridBagLayout());
    card.setBorder(BorderFactory.createEmptyBorder(28, 28, 28, 28));
    card.add(rows, fill(0, 0));
    // Centres the card on the page.
    add(card, new GridBagConstraints());

    JLabel heading = new JLabel(title);
    heading.setFont(AppStyle.TITLE);
    heading.setForeground(AppStyle.TEXT);
    addRow(heading, 0);

    JLabel caption = new JLabel(subtitle);
    caption.setFont(AppStyle.BASE);
    caption.setForeground(AppStyle.MUTED);
    addRow(caption, 20);
  }

  /** Adds a field with a grey caption above it. */
  void addField(String caption, JComponent field) {
    JLabel label = AppStyle.caption(caption);
    label.setLabelFor(field);
    AppStyle.styleField(field);
    addRow(label, 6);
    addRow(field, 14);
  }

  /**
   * Adds a password field with a show/hide toggle button and an optional muted helper hint below.
   */
  void addPasswordField(String caption, JPasswordField field, String hint) {
    JLabel label = AppStyle.caption(caption);
    label.setLabelFor(field);
    AppStyle.styleField(field);

    char defaultEcho = field.getEchoChar();
    JButton toggle = AppStyle.chipButton("Show");
    toggle.setToolTipText("Show or hide password");
    toggle.setFocusable(true);
    toggle.addActionListener(
        e -> {
          boolean revealing = field.getEchoChar() != (char) 0;
          field.setEchoChar(revealing ? (char) 0 : defaultEcho);
          toggle.setText(revealing ? "Hide" : "Show");
        });

    JPanel row = new JPanel(new BorderLayout(8, 0));
    row.setOpaque(false);
    row.add(field, BorderLayout.CENTER);
    row.add(toggle, BorderLayout.EAST);

    addRow(label, 6);
    if (hint != null && !hint.isEmpty()) {
      addRow(row, 4);
      JLabel hintLabel = new JLabel(hint);
      hintLabel.setFont(AppStyle.SMALL);
      hintLabel.setForeground(AppStyle.MUTED);
      addRow(hintLabel, 14);
    } else {
      addRow(row, 14);
    }
  }

  /** Adds the error banner. It stays hidden until {@link #showError} gives it a message. */
  void addErrorBanner(JLabel banner) {
    banner.setFont(AppStyle.BASE);
    banner.setForeground(AppStyle.ERROR_TEXT);
    banner.setBackground(AppStyle.ERROR_BACKGROUND);
    banner.setOpaque(true);
    banner.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
    showError(banner, "");
    addRow(banner, 14);
  }

  /** Adds the main action (filled) above the secondary one (outlined). */
  void addButtons(JButton primary, JButton secondary) {
    addRow(primary, 8);
    addRow(secondary, 0);
  }

  /**
   * Shows a message in the banner, or hides the banner when the message is empty. A message with
   * several lines (separated by {@code \n}) is shown with each line on its own row.
   *
   * @param banner a label added with {@link #addErrorBanner}
   * @param message the error to show; empty to hide the banner
   */
  static void showError(JLabel banner, String message) {
    boolean hasError = !message.isEmpty();
    banner.setText(hasError ? toLabelText(message) : " ");
    banner.setVisible(hasError);
  }

  /** A JLabel shows only one line of plain text, so multi-line messages are turned into HTML. */
  private static String toLabelText(String message) {
    if (!message.contains("\n")) {
      return message;
    }
    String escaped = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    return "<html>" + escaped.replace("\n", "<br>") + "</html>";
  }

  /** Adds a full-width row with the given space below it. */
  private void addRow(JComponent component, int spaceBelow) {
    GridBagConstraints c = fill(0, nextRow++);
    c.insets = new Insets(0, 0, spaceBelow, 0);
    rows.add(component, c);
  }

  private static GridBagConstraints fill(int x, int y) {
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = x;
    c.gridy = y;
    c.weightx = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    return c;
  }
}
