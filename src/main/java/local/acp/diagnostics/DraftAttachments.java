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
    private final Consumer<Path> openImage;
    private final java.util.ArrayList<SwingWorker<ImageIcon,Void>> loads = new java.util.ArrayList<>();
    private List<Path> paths = List.of();
    private boolean expanded, editable;

    DraftAttachments(Consumer<Path> remove) {
        this(remove, null);
    }

    DraftAttachments(Consumer<Path> remove, Consumer<Path> openImage) {
        super(new BorderLayout(4, 0));
        this.remove = remove;
        this.openImage = openImage == null ? this::openWithSystemViewer : openImage;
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
        Path reveal = files.stream().filter(p -> !paths.contains(p) && AttachmentThumbnail.candidate(p)).reduce((a,b)->b).orElse(null);
        paths = List.copyOf(files);
        if (paths.size() <= COLUMNS) expanded = false;
        else if (reveal != null && paths.indexOf(reveal) >= COLUMNS) expanded = true;
        render();
        if (reveal != null && paths.indexOf(reveal)>=COLUMNS) {
            Component added=grid.getComponent(paths.indexOf(reveal));
            SwingUtilities.invokeLater(()->{if(added.getParent()==grid)grid.scrollRectToVisible(added.getBounds());});
        }
    }

    private void render() {
        for(var load:loads)load.cancel(true);
        loads.clear();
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
        int rowHeight = 0;
        for(Component cell:grid.getComponents())rowHeight=Math.max(rowHeight,cell.getPreferredSize().height);
        // Two rows at most; keep the instruction and its enqueue action in reach.
        int visibleRows = Math.min(2, rows);
        scroll.setPreferredSize(new Dimension(1, visibleRows * rowHeight + Math.max(0, visibleRows - 1) * 3));
        scroll.getViewport().setViewPosition(new Point(0, 0));
        setVisible(count > 0);
        revalidate(); repaint();
    }

    private JPanel chip(Path path) {
        boolean picture=AttachmentThumbnail.candidate(path);
        var chip = picture ? new JPanel(null){
            @Override public void doLayout(){
                int width=Math.min(getWidth(),AttachmentThumbnail.SIDE+12);
                getComponent(0).setBounds(Math.max(0,width-22),0,Math.min(width,22),22);
                getComponent(1).setBounds(0,2,Math.min(width,AttachmentThumbnail.SIDE),AttachmentThumbnail.SIDE);
            }
        } : new JPanel();
        var label = picture ? null : new JLabel();
        var imageButton = picture ? new JButton() : null;
        JComponent preview = picture ? imageButton : label;
        if (label != null) {
        label.putClientProperty("html.disable", true);
        label.setText(displayName(path));
        label.setToolTipText(path.toString());
        label.setMinimumSize(new Dimension(0, label.getPreferredSize().height));
        }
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
        if(picture){
            int side=AttachmentThumbnail.SIDE;
            chip.setPreferredSize(new Dimension(side+12,side+4));
            imageButton.setText(displayName(path));
            imageButton.putClientProperty("html.disable", true);
            imageButton.setToolTipText("打开图片："+path);
            imageButton.getAccessibleContext().setAccessibleName("打开图片："+displayName(path));
            imageButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            imageButton.setContentAreaFilled(false);
            imageButton.setMargin(new Insets(0,0,0,0));
            imageButton.addActionListener(e -> openImage.accept(path));
            close.setOpaque(true);
            chip.add(close);chip.add(preview);
            var load=new SwingWorker<ImageIcon,Void>(){
                protected ImageIcon doInBackground()throws Exception{var image=AttachmentThumbnail.read(path);return image==null?null:new ImageIcon(image);}
                protected void done(){
                    if(isCancelled())return;
                    try{var icon=get();if(icon!=null){imageButton.setText("");imageButton.setIcon(icon);return;}}
                    catch(java.util.concurrent.ExecutionException ignored){}catch(InterruptedException e){Thread.currentThread().interrupt();}
                    imageButton.setToolTipText("无法显示缩略图，点击尝试打开："+path);
                }
            };loads.add(load);load.execute();
        }else{
            chip.setLayout(new BoxLayout(chip, BoxLayout.LINE_AXIS));
            chip.add(label); chip.add(Box.createHorizontalStrut(3)); chip.add(close); chip.add(Box.createHorizontalGlue());
        }
        return chip;
    }

    private void openWithSystemViewer(Path path) {
        new SwingWorker<Void,Void>() {
            protected Void doInBackground() throws Exception {
                if (!java.nio.file.Files.isRegularFile(path)) throw new java.io.IOException("图片文件不存在或不可读取");
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                    throw new java.io.IOException("系统不支持打开图片");
                Desktop.getDesktop().open(path.toFile());
                return null;
            }
            protected void done() {
                try { get(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (java.util.concurrent.ExecutionException e) {
                    JOptionPane.showMessageDialog(DraftAttachments.this,
                            "无法打开图片，请检查文件是否存在及系统图片查看器是否可用。\n"+path,
                            "无法打开图片", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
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
        for (Component cell : grid.getComponents()) {
            var chip = (JPanel) cell;
            for (Component c : chip.getComponents())
                if (c instanceof JButton button && "×".equals(button.getText())) button.setEnabled(value);
        }
    }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
}
