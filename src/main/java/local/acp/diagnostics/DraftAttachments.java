package local.acp.diagnostics;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;

/** A compact view of the ordered draft; removing a reference never touches the file. */
final class DraftAttachments extends JPanel {
    private static final int COLUMNS = 2;
    private static final class Grid extends JPanel implements Scrollable {
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int axis, int direction) { return getFontMetrics(getFont()).getHeight(); }
        public int getScrollableBlockIncrement(Rectangle r, int axis, int direction) { return r.height; }
    }
    private final JPanel grid = new Grid();
    private final JScrollPane scroll = new JScrollPane(grid,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    final JButton more = QueueStyle.button("",QueueStyle.Weight.OUTLINE);
    private final Consumer<Path> remove;
    private List<Path> paths = List.of();
    private boolean expanded, editable;

    DraftAttachments(Consumer<Path> remove) {
        super(new BorderLayout(4, 0));
        this.remove = remove;
        getAccessibleContext().setAccessibleName("这条任务的附件");
        scroll.setBorder(null);
        scroll.setFocusable(false);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll);
        var controls = new JPanel(new BorderLayout());
        controls.add(more, BorderLayout.NORTH);
        add(controls, BorderLayout.LINE_END);
        more.setMargin(new Insets(1, 4, 1, 4));
        more.addActionListener(e -> { expanded = !expanded; render(); });
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setVisible(false);
    }

    void showFiles(List<Path> files) {
        paths = List.copyOf(files);
        if (paths.size() <= COLUMNS) expanded = false;
        render();
    }

    private void render() {
        grid.removeAll();
        int count = expanded ? paths.size() : Math.min(COLUMNS, paths.size());
        grid.setLayout(new GridLayout(0, Math.max(1, Math.min(COLUMNS, count)), 6, 3));
        for (Path path : paths.subList(0, count)) grid.add(chip(path));
        more.setText(expanded ? "收起" : "+" + (paths.size() - count));
        String disclosure = expanded ? "收起附件列表" : "展开其余 " + (paths.size() - count) + " 个附件";
        more.getAccessibleContext().setAccessibleName(disclosure);
        more.setToolTipText(disclosure);
        more.getParent().setVisible(paths.size() > COLUMNS);
        int rows = (count + COLUMNS - 1) / COLUMNS;
        int rowHeight = count == 0 ? 0 : grid.getComponent(0).getPreferredSize().height;
        // Two rows at most; keep the instruction and its enqueue action in reach.
        int visibleRows = Math.min(2, rows);
        scroll.setPreferredSize(new Dimension(1, visibleRows * rowHeight + Math.max(0, visibleRows - 1) * 3));
        scroll.getViewport().setViewPosition(new Point(0, 0));
        setVisible(count > 0);
        revalidate(); repaint();
    }

    private JPanel chip(Path path) {
        var chip = new JPanel();
        chip.setLayout(new BoxLayout(chip, BoxLayout.LINE_AXIS));
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(displayName(path));
        label.setToolTipText(path.toString());
        label.setMinimumSize(new Dimension(0, label.getPreferredSize().height));
        var close = QueueStyle.button("×",QueueStyle.Weight.QUIET);
        close.setBorder(BorderFactory.createEmptyBorder(2,5,2,5));
        close.setMargin(new Insets(1, 4, 1, 4));
        close.getAccessibleContext().setAccessibleName("移除草稿附件：" + path);
        close.setToolTipText("从草稿移除：" + path);
        close.setEnabled(editable);
        close.addActionListener(e -> { if (editable) remove.accept(path); });
        close.addFocusListener(new FocusAdapter() {
            public void focusGained(FocusEvent e) { chip.scrollRectToVisible(new Rectangle(chip.getSize())); }
        });
        chip.add(label); chip.add(Box.createHorizontalStrut(3)); chip.add(close); chip.add(Box.createHorizontalGlue());
        return chip;
    }

    private String displayName(Path path) {
        // Shortest directory suffix that distinguishes e.g. src/Main.kt from test/Main.kt.
        Path suffix = path.getFileName();
        for (int i = path.getNameCount() - 1; i > 0; i--) {
            Path candidate = suffix;
            if (paths.stream().noneMatch(p -> !p.equals(path) && p.endsWith(candidate))) return suffix.toString();
            suffix = path.subpath(i - 1, path.getNameCount());
        }
        Path candidate = suffix;
        return paths.stream().anyMatch(p -> !p.equals(path) && p.endsWith(candidate)) ? path.toString() : suffix.toString();
    }

    void setEditable(boolean value) {
        if (editable == value) return;
        editable = value;
        for (Component cell : grid.getComponents()) for (Component c : ((JPanel) cell).getComponents())
            if (c instanceof JButton) c.setEnabled(value);
    }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
}
