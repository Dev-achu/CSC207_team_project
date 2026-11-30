package view;

import view.common.AppStyle;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Offers common ticker shortcuts without making market-data requests while typing. */
final class TickerSuggestions {
    private static final int MAX_RESULTS = 6;
    private static final List<String> TICKERS = List.of(
            "AAPL", "AMD", "AMZN", "BABA", "BND", "BRK.B", "COST", "DIS", "GLD", "GOOGL",
            "HD", "INTC", "JPM", "KO", "META", "MSFT", "NFLX", "NVDA", "ORCL", "PLTR",
            "RY.TRT", "SHOP", "SNOW", "SOFI", "SPOT", "SPY", "SQM", "SU.TRT", "SUI", "SUSL",
            "TD.TRT", "TLT", "TSLA", "TSM", "V", "WMT", "XIU.TRT");

    private final JTextField input;
    private final Runnable search;
    private final JPopupMenu popup = new JPopupMenu();
    private final JList<String> options = new JList<>();

    /** Connects the popup to ticker edits, keyboard navigation, and mouse selection. */
    TickerSuggestions(JTextField input, Runnable search) {
        this.input = input;
        this.search = search;
        popup.setFocusable(false);
        popup.setBorder(BorderFactory.createLineBorder(AppStyle.CARD_BORDER));
        options.setFocusable(false);
        options.setFont(AppStyle.BASE);
        options.setBackground(AppStyle.CARD);
        options.setForeground(AppStyle.TEXT);
        options.setSelectionBackground(AppStyle.ACCENT);
        options.setSelectionForeground(AppStyle.CARD);
        options.setFixedCellHeight(26);
        options.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        options.getAccessibleContext().setAccessibleName("Ticker suggestions");
        popup.add(options);

        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                refresh();
            }
        });
        input.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                hide();
            }
        });
        options.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                int index = options.locationToIndex(event.getPoint());
                if (SwingUtilities.isLeftMouseButton(event) && index >= 0
                        && options.getCellBounds(index, index).contains(event.getPoint())) {
                    options.setSelectedIndex(index);
                    acceptSelection();
                }
            }
        });
        bind("DOWN", () -> moveSelection(1));
        bind("UP", () -> moveSelection(-1));
        bind("ESCAPE", this::hide);
    }

    /** Returns up to six local ticker matches for the typed prefix. */
    static List<String> matchingTickers(String text) {
        String prefix = text.strip().toUpperCase(Locale.ROOT);
        if (prefix.isEmpty()) {
            return List.of();
        }
        return TICKERS.stream().filter(ticker -> ticker.startsWith(prefix)).limit(MAX_RESULTS)
                .collect(Collectors.toList());
    }

    /** Updates the dropdown while the ticker field is visible and focused. */
    private void refresh() {
        List<String> matches = matchingTickers(input.getText());
        if (matches.isEmpty() || !input.isEnabled() || !input.isShowing() || !input.isFocusOwner()) {
            hide();
            return;
        }
        options.setListData(matches.toArray(new String[0]));
        options.setPreferredSize(new Dimension(input.getWidth(), matches.size() * options.getFixedCellHeight()));
        if (popup.isVisible()) {
            popup.pack();
        } else {
            popup.show(input, 0, input.getHeight());
        }
    }

    /** Moves the highlighted row in the arrow key's direction. */
    private void moveSelection(int step) {
        if (!popup.isVisible()) {
            refresh();
        }
        if (popup.isVisible()) {
            int index = options.getSelectedIndex();
            int last = options.getModel().getSize() - 1;
            int next = index < 0 && step < 0 ? last : Math.max(0, Math.min(last, index + step));
            options.setSelectedIndex(next);
        }
    }

    /** Searches for the highlighted ticker and reports whether a selection was accepted. */
    boolean acceptSelection() {
        String selected = options.getSelectedValue();
        if (!popup.isVisible() || selected == null) {
            return false;
        }
        input.setText(selected);
        hide();
        search.run();
        return true;
    }

    /** Dismisses the suggestions popup. */
    void hide() {
        popup.setVisible(false);
    }

    /** Registers a popup shortcut for use while the ticker field has focus. */
    private void bind(String key, Runnable action) {
        input.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), "tickerSuggestions" + key);
        input.getActionMap().put("tickerSuggestions" + key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }
}
