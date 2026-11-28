package terminator.llm;

import e.util.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.util.Objects;
import java.util.Optional;
import java.util.function.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.text.*;
import terminator.*;

/**
 * The small panel in the top-right corner of a terminal that shows a suggestion's progress and text,
 * with a "Request" row at the bottom showing what was asked. It stays open until the user closes it
 * (see LlmSuggestController), so it can be read while working. See section 8 of the plan.
 *
 * The request box is the one component that takes keyboard focus, and only while the user is editing a
 * request; the rest of the time typing goes to the terminal. Focus is handed back by the returnFocus
 * action whenever editing ends.
 */
public final class SuggestionOverlay extends JPanel {
    private static final int MARGIN = 12;
    private static final int PADDING = 8;
    private static final int ARC = 10;

    private final JLabel status = new JLabel(" ");
    private final JTextArea body = new JTextArea();
    private final JScrollPane bodyScrollPane = new JScrollPane(body);
    private final JButton copyButton = new JButton("Copy");
    private final JButton insertButton = new JButton("Insert");
    private final JButton closeButton = new JButton("\u00d7");
    private final JPanel header = new JPanel(new BorderLayout(PADDING, 0));
    private final JLabel hint = new JLabel(CLOSE_HINT);
    private String copyText = "";
    private Color background = Color.WHITE;
    private Color borderColor = Color.GRAY;
    private Color textColor = Color.BLACK;
    private Color dimColor = Color.GRAY;

    // The "Request" row: what was asked, either shown as text with an Edit button, or in a box being typed into.
    private static final String VIEW_CARD = "view";
    private static final String EDIT_CARD = "edit";
    private static final String CLOSE_HINT = "Esc to close";
    private final JLabel requestCaption = new JLabel("Request:");
    private final JLabel requestView = new JLabel();
    private final JTextField requestField = new JTextField();
    private final JButton requestButton = new JButton("Edit");
    private final JPanel requestCards = new JPanel(new CardLayout());
    private final JPanel requestRow = new JPanel(new BorderLayout(PADDING, 0));
    private String requestText = "";
    private boolean editingRequest = false;
    private String hintBeforeEditing = CLOSE_HINT;
    private Consumer<String> askAction = request -> {};
    private Runnable returnFocusAction = () -> {};

    public SuggestionOverlay() {
        super(new BorderLayout(0, PADDING / 2));
        setOpaque(false);
        setVisible(false);
        setBorder(new EmptyBorder(PADDING, PADDING + 2, PADDING, PADDING + 2));

        body.setEditable(false);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setOpaque(false);
        ((DefaultCaret) body.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);

        bodyScrollPane.setOpaque(false);
        bodyScrollPane.getViewport().setOpaque(false);
        bodyScrollPane.setBorder(null);
        bodyScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        copyButton.addActionListener(event -> copyToClipboard());
        copyButton.setEnabled(false);
        insertButton.setVisible(false);
        insertButton.setToolTipText("Put the command on the command line without running it (Tab)");
        closeButton.setToolTipText("Close (Esc)");
        closeButton.setBorderPainted(false);
        closeButton.setContentAreaFilled(false);
        closeButton.setMargin(new Insets(0, 0, 0, 0));

        header.setOpaque(false);
        header.add(status, BorderLayout.CENTER);
        header.add(closeButton, BorderLayout.EAST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setOpaque(false);
        buttons.add(copyButton);
        buttons.add(insertButton);

        JPanel footer = new JPanel(new BorderLayout(PADDING, 0));
        footer.setOpaque(false);
        footer.add(buttons, BorderLayout.WEST);
        footer.add(hint, BorderLayout.EAST);

        initRequestRow();

        // The request row and the footer share the bottom, so layoutWithin's chrome height covers both.
        JPanel bottom = new JPanel(new BorderLayout(0, PADDING / 2));
        bottom.setOpaque(false);
        bottom.add(requestRow, BorderLayout.NORTH);
        bottom.add(footer, BorderLayout.SOUTH);

        add(header, BorderLayout.NORTH);
        add(bodyScrollPane, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        // Everything but the request box stays unfocusable, so typing goes to the terminal.
        for (Component component : new Component[] { this, header, status, closeButton, body, bodyScrollPane, bodyScrollPane.getViewport(), bodyScrollPane.getVerticalScrollBar(), copyButton, insertButton, hint, buttons, footer, bottom, requestRow, requestCards, requestCaption, requestView, requestButton }) {
            component.setFocusable(false);
        }
    }

    private void initRequestRow() {
        requestView.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                editRequest(currentRequest());
            }
        });

        // Tab would otherwise move the focus rather than reaching the key binding below.
        requestField.setFocusTraversalKeysEnabled(false);
        requestField.addActionListener(event -> submitRequest());
        ComponentUtilities.initKeyBinding(requestField, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), new OverlayAction("cancel-request", this::cancelEditing));
        ComponentUtilities.initKeyBinding(requestField, KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), new OverlayAction("leave-request", this::cancelEditing));

        requestButton.addActionListener(event -> {
            if (editingRequest) {
                submitRequest();
            } else {
                editRequest(currentRequest());
            }
        });

        requestCards.setOpaque(false);
        requestCards.add(requestView, VIEW_CARD);
        requestCards.add(requestField, EDIT_CARD);

        requestRow.setOpaque(false);
        requestRow.add(requestCaption, BorderLayout.WEST);
        requestRow.add(requestCards, BorderLayout.CENTER);
        requestRow.add(requestButton, BorderLayout.EAST);
        showRequest("");
    }

    private static final class OverlayAction extends AbstractAction {
        private final Runnable action;

        private OverlayAction(String name, Runnable action) {
            super(name);
            this.action = action;
        }

        public void actionPerformed(ActionEvent event) {
            action.run();
        }
    }

    /**
     * Sets what the overlay's buttons do.
     *
     * @param close the close button and Esc
     * @param insert the Insert button
     * @param ask asks the LLM the request the user has typed
     * @param returnFocus gives the keyboard focus back to the terminal when the user has finished typing a request
     */
    public void setActions(Runnable close, Runnable insert, Consumer<String> ask, Runnable returnFocus) {
        closeButton.addActionListener(event -> close.run());
        insertButton.addActionListener(event -> insert.run());
        askAction = ask;
        returnFocusAction = returnFocus;
    }

    /**
     * Shows or hides the Insert button, which is only for a suggested command.
     */
    public void setInsertAvailable(boolean available) {
        insertButton.setVisible(available);
        relayout();
    }

    /**
     * Shows the overlay, empty, with the given status, styled to match the terminal.
     */
    public void start(String statusText, Font terminalFont, int fontPercent) {
        reset(terminalFont, fontPercent);
        showRequest("");
        setStatus(statusText);
        relayout();
    }

    /**
     * Opens the overlay with the request box ready to be typed into, without sending anything. An answer
     * that's already showing is left alone, so a follow-up request can be typed while reading it.
     */
    public void startRequestEntry(Font terminalFont, int fontPercent, String initialRequest) {
        if (!isVisible()) {
            reset(terminalFont, fontPercent);
            setStatus("Ask the LLM");
        }
        editRequest(initialRequest);
        relayout();
    }

    private void reset(Font terminalFont, int fontPercent) {
        applyStyle(terminalFont, fontPercent);
        body.setText("");
        copyText = "";
        body.setForeground(foreground());
        copyButton.setEnabled(false);
        insertButton.setVisible(false);
        setHint(CLOSE_HINT);
        setVisible(true);
    }

    /**
     * Shows the request the answer is for, with an Edit button. A blank request means there wasn't one:
     * the model was left to work out what would help from what's on the screen.
     */
    public void showRequest(String request) {
        boolean wasEditing = editingRequest;
        editingRequest = false;
        requestText = Objects.requireNonNullElse(request, "").strip();
        requestView.setText(requestText.isEmpty() ? "(worked out from the terminal)" : requestText);
        requestView.setToolTipText(requestText.isEmpty() ? "Click to ask something of your own" : requestText);
        requestField.setText(requestText);
        requestButton.setText("Edit");
        requestButton.setToolTipText("Change the request and ask again");
        updateRequestColors();
        ((CardLayout) requestCards.getLayout()).show(requestCards, VIEW_CARD);
        relayout();
        if (wasEditing) {
            returnFocusAction.run();
        }
    }

    /**
     * Puts the request in a box for the user to change, and takes the keyboard focus so they can type.
     */
    public void editRequest(String initialRequest) {
        if (!editingRequest) {
            hintBeforeEditing = hint.getText();
        }
        editingRequest = true;
        requestField.setText(Objects.requireNonNullElse(initialRequest, ""));
        requestField.selectAll();
        requestButton.setText("Ask");
        requestButton.setToolTipText("Ask the LLM this request (Enter)");
        setHint("Enter to ask \u00b7 Esc to cancel");
        ((CardLayout) requestCards.getLayout()).show(requestCards, EDIT_CARD);
        relayout();
        // Once the box has been laid out, so clicking into it puts the caret where it was clicked.
        SwingUtilities.invokeLater(requestField::requestFocusInWindow);
    }

    /**
     * Shows a request worked out while a suggestion is in flight, unless the user has opened the box to
     * type a new one, in which case what they're typing is left alone.
     */
    public void updateRequest(String request) {
        if (!editingRequest) {
            showRequest(request);
        }
    }

    /**
     * The request to start editing from: what's in the box, which is the last request typed there,
     * or the one being shown if the box has never been used ("" if there's neither).
     */
    public String currentRequest() {
        String typed = requestField.getText();
        return typed.isBlank() ? requestText : typed;
    }

    /**
     * The request the user is part-way through typing, if the box is open and isn't empty.
     */
    public Optional<String> pendingRequest() {
        if (!editingRequest) {
            return Optional.empty();
        }
        String request = requestField.getText().strip();
        return request.isEmpty() ? Optional.empty() : Optional.of(request);
    }

    private void submitRequest() {
        String request = requestField.getText().strip();
        if (request.isEmpty()) {
            cancelEditing();
            return;
        }
        setHint(hintBeforeEditing);
        // Hands the focus back before the request starts, so Tab inserts and Esc closes as usual.
        showRequest(request);
        askAction.accept(request);
    }

    private void cancelEditing() {
        if (!editingRequest) {
            return;
        }
        String draft = requestField.getText();
        setHint(hintBeforeEditing);
        showRequest(requestText);
        // Keeps what was typed but not asked, so opening the box again carries on from there.
        requestField.setText(draft);
    }

    private void updateRequestColors() {
        requestView.setForeground(requestText.isEmpty() ? dimColor : textColor);
    }

    public void setStatus(String statusText) {
        status.setText(statusText);
    }

    public void setHint(String hintText) {
        hint.setText(hintText);
    }

    /**
     * Copies what Copy copies (just the command, for a command suggestion). Returns false if there's nothing to copy.
     */
    public boolean copyToClipboard() {
        if (!isVisible() || copyText.isBlank()) {
            return false;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(copyText), null);
        setStatus("Copied to the clipboard");
        return true;
    }

    public void appendText(String text) {
        boolean wasAtBottom = isScrolledToBottom();
        body.append(text);
        copyText = body.getText();
        copyButton.setEnabled(!copyText.isBlank());
        relayout();
        if (wasAtBottom) {
            // Follow the text as it streams in, unless the user has scrolled up to read.
            SwingUtilities.invokeLater(() -> body.scrollRectToVisible(new Rectangle(0, body.getHeight() - 1, 1, 1)));
        }
    }

    public String getText() {
        return body.getText();
    }

    /**
     * Replaces the streamed text with the finished reply, so a command is shown, and copied, without its "COMMAND:" label.
     */
    public void showReply(String statusText, SuggestionReply reply) {
        setStatus(statusText);
        body.setText(reply.displayText());
        copyText = reply.copyText();
        copyButton.setEnabled(!copyText.isBlank());
        relayout();
    }

    /**
     * Explains why a command couldn't be inserted, below the command itself.
     */
    public void showNotInserted(SuggestionReply reply, String problem) {
        setStatus("Copied instead of inserting");
        setHint(CLOSE_HINT);
        insertButton.setVisible(false);
        body.setText(reply.displayText() + "\n\n(Not inserted because " + problem + ".)");
        relayout();
    }

    public void showError(String statusText, String message) {
        setStatus(statusText);
        body.setForeground(errorColor());
        body.setText(message);
        copyText = message;
        copyButton.setEnabled(true);
        setVisible(true);
        relayout();
    }

    public void close() {
        if (isVisible()) {
            boolean wasEditing = editingRequest;
            editingRequest = false;
            setVisible(false);
            relayout();
            if (wasEditing) {
                returnFocusAction.run();
            }
        }
    }

    /**
     * Positions the overlay in the top-right corner of a parent of the given size, leaving rightInset
     * pixels clear for the terminal's scroll bar.
     */
    public void layoutWithin(int parentWidth, int parentHeight, int rightInset) {
        if (!isVisible()) {
            return;
        }
        int available = Math.max(0, parentWidth - rightInset - 2 * MARGIN);
        int charWidth = body.getFontMetrics(body.getFont()).charWidth('m');
        // 40 columns is enough to read an answer in, but cramped for typing a request into.
        int minimumColumns = editingRequest ? 60 : 40;
        int width = Math.min(available, Math.max(parentWidth / 2, minimumColumns * charWidth));

        Insets insets = getInsets();
        int textWidth = Math.max(1, width - insets.left - insets.right - bodyScrollPane.getVerticalScrollBar().getPreferredSize().width);
        // A wrapping JTextArea's preferred height depends on its width.
        body.setSize(textWidth, Short.MAX_VALUE);
        int bodyHeight = body.getPreferredSize().height;
        BorderLayout layout = (BorderLayout) getLayout();
        int chromeHeight = insets.top + insets.bottom + header.getPreferredSize().height + ((JComponent) layout.getLayoutComponent(BorderLayout.SOUTH)).getPreferredSize().height + 2 * layout.getVgap();
        int maxHeight = Math.max(chromeHeight + 3 * body.getFontMetrics(body.getFont()).getHeight(), parentHeight * 40 / 100);
        int height = Math.min(Math.max(0, parentHeight - 2 * MARGIN), Math.min(maxHeight, chromeHeight + bodyHeight + 2));

        setBounds(parentWidth - rightInset - MARGIN - width, MARGIN, width, height);
        validate();
    }

    @Override protected void paintComponent(Graphics oldGraphics) {
        Graphics2D g = (Graphics2D) oldGraphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(background);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
            g.setColor(borderColor);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
        } finally {
            g.dispose();
        }
        super.paintComponent(oldGraphics);
    }

    private void relayout() {
        Container parent = getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
        }
    }

    private boolean isScrolledToBottom() {
        BoundedRangeModel model = bodyScrollPane.getVerticalScrollBar().getModel();
        return model.getValue() + model.getExtent() >= model.getMaximum() - 2;
    }

    private void applyStyle(Font terminalFont, int fontPercent) {
        float size = Math.max(8f, terminalFont.getSize2D() * fontPercent / 100f);
        Font font = terminalFont.deriveFont(size);
        Color terminalBackground = Terminator.getPreferences().getColor(TerminatorPreferences.BACKGROUND_COLOR);
        Color terminalForeground = foreground();
        background = mix(terminalBackground, terminalForeground, 0.08, 242);
        borderColor = Terminator.getPreferences().getColor(TerminatorPreferences.SELECTION_COLOR);

        textColor = terminalForeground;
        dimColor = mix(terminalForeground, terminalBackground, 0.4, 255);

        body.setFont(font);
        hint.setFont(font);
        copyButton.setFont(font);
        insertButton.setFont(font);
        requestButton.setFont(font);
        requestCaption.setFont(font.deriveFont(Font.BOLD));
        requestCaption.setForeground(dimColor);
        requestView.setFont(font);
        requestField.setFont(font);
        requestField.setOpaque(true);
        requestField.setBackground(terminalBackground);
        requestField.setForeground(terminalForeground);
        requestField.setCaretColor(terminalForeground);
        requestField.setSelectionColor(borderColor);
        requestField.setSelectedTextColor(terminalForeground);
        requestField.setBorder(new CompoundBorder(new LineBorder(borderColor, 1, true), new EmptyBorder(1, 4, 1, 4)));
        updateRequestColors();
        status.setFont(font.deriveFont(Font.BOLD));
        status.setForeground(terminalForeground);
        closeButton.setFont(font.deriveFont(Font.BOLD, size * 1.2f));
        closeButton.setForeground(terminalForeground);
        hint.setForeground(dimColor);
        body.setSelectionColor(borderColor);
    }

    private static Color foreground() {
        return Terminator.getPreferences().getColor(TerminatorPreferences.FOREGROUND_COLOR);
    }

    private static Color errorColor() {
        // The palette's red, bright on dark backgrounds so it stays readable.
        Color background = Terminator.getPreferences().getColor(TerminatorPreferences.BACKGROUND_COLOR);
        boolean dark = (0.299 * background.getRed() + 0.587 * background.getGreen() + 0.114 * background.getBlue()) < 128;
        return Palettes.getColor(dark ? 9 : 1);
    }

    private static Color mix(Color base, Color other, double otherFraction, int alpha) {
        return new Color(
                (int) Math.round(base.getRed() * (1 - otherFraction) + other.getRed() * otherFraction),
                (int) Math.round(base.getGreen() * (1 - otherFraction) + other.getGreen() * otherFraction),
                (int) Math.round(base.getBlue() * (1 - otherFraction) + other.getBlue() * otherFraction),
                alpha);
    }
}
