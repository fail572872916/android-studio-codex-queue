package local.acp.diagnostics;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import static local.acp.diagnostics.QueueStyle.*;

/** Native components only; use the IDE's current look and feel, colors and font sizes. */
class QueuePanelView extends JPanel {
    final JButton mode=button("",Weight.OUTLINE), more=button("更多…",Weight.QUIET), addTask=button("加入队列",Weight.PRIMARY),
            up=button("上移",Weight.QUIET), down=button("下移",Weight.QUIET), edit=button("编辑",Weight.OUTLINE), remove=button("移除",Weight.OUTLINE), detail=button("详情",Weight.QUIET);
    final Badge status=new Badge();
    final JButton statsDetails=button("明细",Weight.QUIET);
    final JButton projectReport=button("项目报表",Weight.OUTLINE);
    final JLabel statsDone=new JLabel(), statsCounts=new JLabel();
    final JProgressBar statsProgress=new JProgressBar();
    final JLabel room=new JLabel("项目："), pendingTitle=heading("等待队列",Mark.LIST), count=new JLabel("0 项"), shortcut=new JLabel();
    final JTextArea current=text(1,false), hint=text(1,false), feedback=text(1,false);
    final AttachmentTextArea input=new AttachmentTextArea(3,1){
        @Override protected void paintComponent(Graphics g){super.paintComponent(g);if(getDocument().getLength()!=0)return;
            Graphics marker=g.create();try{marker.setColor(infoColor(getForeground()));var in=getInsets();marker.drawString("输入任务说明…",in.left+1,in.top+marker.getFontMetrics().getAscent());}finally{marker.dispose();}}
    };
    final DefaultListModel<SerialQueueState.Row> model=new DefaultListModel<>();
    final JList<SerialQueueState.Row> waiting=new JList<>(model);
    final JMenuItem batch=new JMenuItem("按行批量预排…"), history=new JMenuItem("查看本轮任务…"),
            diagnostics=new JMenuItem("查看诊断…"), copy=new JMenuItem("复制诊断"), end=new JMenuItem("结束本轮…");
    final JCheckBoxMenuItem notifications=new JCheckBoxMenuItem("完成与异常通知",true);
    final JCheckBoxMenuItem completionSound=new JCheckBoxMenuItem("队列完成提示音",true);
    final JMenuItem previewSound=new JMenuItem("试听完成提示音");
    private final JPanel edits=flat(new GridBagLayout());
    private final CardLayout listCards=new CardLayout();
    private final JPanel listContainer=new JPanel(listCards);
    final JButton chooseFiles=button("添加文件…",Weight.QUIET);
    final JButton paste=button("粘贴",Weight.QUIET);
    private List<Path> files=List.of();
    final DraftAttachments attachments=new DraftAttachments(this::detach);
    private boolean batchAllowed;
    Path chooserRoot, clipboardDirectory;
    private boolean canCompose, hasCapacity;
    private Runnable draftListener=()->{};
    private static JTextArea text(int rows,boolean editable){var a=new JTextArea(rows,1);a.setLineWrap(true);a.setWrapStyleWord(true);a.setEditable(editable);if(!editable){a.setOpaque(false);a.setFocusable(false);} a.setFont(UIManager.getFont("Label.font"));return a;}
    private static void plain(JLabel l){l.putClientProperty("html.disable",true);}
    private static Color infoColor(Color fallback){Color color=UIManager.getColor("Label.infoForeground");return color==null?fallback:color;}
    private static JPanel stack(JComponent top,JComponent body,int gap){var p=flat(new BorderLayout(0,gap));p.add(top,BorderLayout.NORTH);p.add(body);return p;}
    private static JPanel ends(JComponent left,JComponent right){var p=flat(new BorderLayout(6,0));p.add(left);p.add(right,BorderLayout.LINE_END);return p;}
    /** Keep the list elastic; if even its minimum won't fit, scroll the entire tool window. */
    private static final class Surface extends JPanel implements Scrollable {
        Surface(){super(new BorderLayout());}
        public Dimension getPreferredScrollableViewportSize(){return new Dimension(340,Math.max(420,getMinimumSize().height));}
        @Override public Dimension getMinimumSize(){var base=super.getMinimumSize();var layout=(BorderLayout)getLayout();
            for(String side:new String[]{BorderLayout.NORTH,BorderLayout.SOUTH}){Component c=layout.getLayoutComponent(side);if(c!=null)base.height+=Math.max(0,c.getPreferredSize().height-c.getMinimumSize().height);}
            return base;}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return getParent()!=null && getParent().getHeight()>=getMinimumSize().height;}
        @Override public Dimension getPreferredSize(){if(getParent() instanceof JViewport vp && vp.getWidth()>0)return new Dimension(vp.getWidth(),Math.max(vp.getHeight(),getMinimumSize().height));return super.getPreferredSize();}
        private final java.beans.PropertyChangeListener revealFocus=e->{if(e.getNewValue() instanceof JComponent c&&SwingUtilities.isDescendingFrom(c,this)&&getParent() instanceof JViewport vp&&vp.getHeight()<getHeight()){
            Rectangle r=SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),this);if(c instanceof JTextArea a)try{var caret=a.modelToView2D(a.getCaretPosition());if(caret!=null)r=SwingUtilities.convertRectangle(c,caret.getBounds(),this);}catch(javax.swing.text.BadLocationException ignored){}scrollRectToVisible(r);}};
        @Override public void addNotify(){super.addNotify();KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner",revealFocus);}
        @Override public void removeNotify(){KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("focusOwner",revealFocus);super.removeNotify();}
        public int getScrollableUnitIncrement(Rectangle r,int axis,int dir){return getFontMetrics(getFont()).getHeight();}
        public int getScrollableBlockIncrement(Rectangle r,int axis,int dir){return Math.max(1,r.height-getScrollableUnitIncrement(r,axis,dir));}
    }
    QueuePanelView(){
        super(new BorderLayout());plain(room);plain(status);
        input.setLineWrap(true);input.setWrapStyleWord(true);input.setFont(UIManager.getFont("Label.font"));input.getAccessibleContext().setAccessibleName("新建任务：任务说明");
        for(var l:new JLabel[]{room,shortcut,count})l.setForeground(infoColor(l.getForeground()));hint.setForeground(infoColor(hint.getForeground()));
        var surface=new Surface();var outer=new JScrollPane(surface,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);outer.setBorder(null);outer.setViewportBorder(null);add(outer);
        for(var b:new JButton[]{mode,more,chooseFiles,up,down,edit,remove,detail,addTask})b.setMargin(new Insets(3,7,3,7));
        var context=ends(room,more);context.setBorder(new EmptyBorder(3,12,2,12));
        int mod=System.getProperty("os.name", "").startsWith("Mac")?InputEvent.META_DOWN_MASK:InputEvent.CTRL_DOWN_MASK;
        shortcut.setText(mod==InputEvent.META_DOWN_MASK?"⌘ + Enter 入队":"Ctrl + Enter 入队");shortcut.setToolTipText("将整条说明和附件一起加入队列");
        var label=heading("新建任务",Mark.DRAFT);label.setLabelFor(input);
        var draft=flat(new BorderLayout(0,6));draft.setBorder(new EmptyBorder(9,12,12,12));draft.add(ends(label,shortcut),BorderLayout.NORTH);
        input.configurePaste(this::addFiles,this::notifyUser,()->clipboardDirectory);
        paste.setToolTipText(ClipboardImages.PASTE_HINT);paste.addActionListener(e->{input.paste();input.requestFocusInWindow();});
        chooseFiles.addActionListener(e->{JFileChooser fc=new JFileChooser(chooserRoot==null?null:chooserRoot.toFile());fc.setDialogTitle("为这条任务添加文件");fc.setFileSelectionMode(JFileChooser.FILES_ONLY);fc.setMultiSelectionEnabled(true);if(fc.showOpenDialog(this)==JFileChooser.APPROVE_OPTION){addFiles(java.util.Arrays.stream(fc.getSelectedFiles()).map(java.io.File::toPath).toList());input.requestFocusInWindow();}});
        input.setBorder(new EmptyBorder(3,4,3,4));var entry=new JScrollPane(input,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);entry.setBorder(null);entry.setViewportBorder(null);
        // A single editing surface groups the instruction, its files and the enqueue action.
        var card=new JPanel(new BorderLayout()){
            @Override protected void paintComponent(Graphics g){var p=(Graphics2D)g.create();try{p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);p.setColor(input.getBackground());p.fillRoundRect(0,0,getWidth()-1,getHeight()-1,10,10);boolean focused=input.isFocusOwner();p.setColor(focused?color("Component.focusColor",color("Focus.color",input.getForeground())):color("Component.borderColor",mix(getBackground(),input.getForeground(),32)));p.setStroke(new BasicStroke(focused?2f:1f));p.drawRoundRect(1,1,getWidth()-3,getHeight()-3,9,9);}finally{p.dispose();}}
        };card.setOpaque(false);card.setBorder(new EmptyBorder(6,6,6,6));card.add(entry,BorderLayout.NORTH);
        input.addFocusListener(new FocusAdapter(){public void focusGained(FocusEvent e){card.repaint();}public void focusLost(FocusEvent e){card.repaint();}});
        attachments.setBorder(new EmptyBorder(3,0,1,0));card.add(attachments);
        var actions=ends(inline(chooseFiles,paste),addTask);actions.setBorder(new EmptyBorder(4,0,0,0));card.add(actions,BorderLayout.SOUTH);
        draft.add(card);draft.add(feedback,BorderLayout.SOUTH);feedback.setVisible(false);
        var delivery=band(new BorderLayout(0,3));delivery.setBorder(new EmptyBorder(6,12,7,12));
        var statusLine=inline(heading("自动发送",Mark.CONTROLS),Box.createHorizontalStrut(7),status);
        delivery.add(ends(statusLine,mode),BorderLayout.NORTH);delivery.add(hint);
        var upper=flat(new GridBagLayout());var row=new GridBagConstraints();row.gridwidth=GridBagConstraints.REMAINDER;row.fill=GridBagConstraints.HORIZONTAL;row.weightx=1;
        for(var block:new JComponent[]{context,rule(),draft,rule(),delivery,rule()})upper.add(block,row);
        surface.add(upper,BorderLayout.NORTH);
        var mid=new JPanel(new BorderLayout(0,6));mid.setBorder(new EmptyBorder(10,12,10,12));
        current.setBorder(new EmptyBorder(3,23,0,0));
        var active=stack(heading("当前任务",Mark.CURRENT),current,0);
        var stats=flat(new BorderLayout(0,3));
        stats.add(ends(inline(heading("本轮统计",Mark.STATS),Box.createHorizontalStrut(10),statsDone),inline(statsDetails,projectReport)),BorderLayout.NORTH);
        projectReport.setToolTipText("查看项目统计，导出可筛选的网页报表或 CSV");
        statsProgress.setBorder(null);statsProgress.setPreferredSize(new Dimension(1,4));
        statsProgress.setForeground(color("Component.successFocusColor",new Color(0x398565)));
        statsProgress.getAccessibleContext().setAccessibleName("本轮流程完成进度");stats.add(statsProgress);
        statsCounts.setForeground(infoColor(statsCounts.getForeground()));stats.add(statsCounts,BorderLayout.SOUTH);
        statsCounts.setToolTipText("处理中包含提交与结束确认；异常指原生报错或取消；无法确认结果的任务单列为待核对。");
        statsDone.setToolTipText("已观察到原生流程结束并持续就绪；任务结果请在原生会话中核对。");
        statsDetails.getAccessibleContext().setAccessibleName("查看本轮任务明细和执行用时");
        statsDetails.addActionListener(e->history.doClick(0));
        showStats(new SerialQueueState.Stats(0,0,0,0,0));
        var tools=new GridBagConstraints();tools.gridy=0;tools.fill=GridBagConstraints.HORIZONTAL;tools.weightx=1;
        for(var b:new JButton[]{up,down,edit,remove,detail}){edits.add(b,tools);tools.insets=new Insets(0,4,0,0);}
        edits.setBorder(new EmptyBorder(3,0,1,0));
        var pendingHeader=stack(ends(pendingTitle,count),edits,3);
        mid.add(stack(stats,stack(active,pendingHeader,7),8),BorderLayout.NORTH);
        waiting.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);waiting.getAccessibleContext().setAccessibleName("等待队列");
        waiting.setCellRenderer(new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?> list,Object value,int i,boolean sel,boolean focus){super.getListCellRendererComponent(list,"",i,sel,focus);plain(this);var r=(SerialQueueState.Row)value;setText((i<9?"0":"")+(i+1)+"    "+r.preview());setBorder(BorderFactory.createCompoundBorder(getBorder(),new EmptyBorder(6,8,6,8)));return this;}});
        var scroll=new JScrollPane(waiting,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);scroll.setBorder(null);listContainer.add(scroll,"list");
        var empty=new JLabel("暂无等待任务",SwingConstants.CENTER);empty.setOpaque(true);empty.setBackground(waiting.getBackground());empty.setForeground(infoColor(waiting.getForeground()));listContainer.add(empty,"empty");
        listContainer.setBorder(BorderFactory.createLineBorder(color("Component.borderColor",color("Separator.foreground",getForeground()))));listContainer.setMinimumSize(new Dimension(1,waiting.getFontMetrics(waiting.getFont()).getHeight()+18));mid.add(listContainer);
        surface.add(mid);
        var menu=new JPopupMenu();menu.add(batch);menu.add(history);menu.addSeparator();menu.add(notifications);menu.add(completionSound);menu.add(previewSound);menu.addSeparator();menu.add(diagnostics);menu.add(copy);menu.addSeparator();menu.add(end);more.addActionListener(e->menu.show(more,0,more.getHeight()));
        notifications.addItemListener(e->refreshSoundControls());
        completionSound.addItemListener(e->refreshSoundControls());
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,mod),"enqueue");input.getActionMap().put("enqueue",new AbstractAction(){public void actionPerformed(ActionEvent e){if(addTask.isEnabled())addTask.doClick(0);}});
        input.getDocument().addDocumentListener(new DocumentListener(){public void changedUpdate(DocumentEvent e){composeChange();}public void insertUpdate(DocumentEvent e){composeChange();}public void removeUpdate(DocumentEvent e){composeChange();}});
        waiting.addListSelectionListener(e->selection());waiting.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(e.getClickCount()==2 && SwingUtilities.isLeftMouseButton(e) && waiting.getSelectedIndex()>=0 && waiting.getCellBounds(waiting.getSelectedIndex(),waiting.getSelectedIndex()).contains(e.getPoint())){if(edit.isEnabled())edit.doClick(0);else detail.doClick(0);}}});
        waiting.getInputMap().put(KeyStroke.getKeyStroke("ENTER"),"edit");waiting.getActionMap().put("edit",new AbstractAction(){public void actionPerformed(ActionEvent e){if(edit.isEnabled())edit.doClick(0);else if(detail.isEnabled())detail.doClick(0);}});selection();
    }
    private void refreshSoundControls(){completionSound.setEnabled(notifications.isSelected());previewSound.setEnabled(notifications.isSelected()&&completionSound.isSelected());}
    void showStats(SerialQueueState.Stats s){
        statsDone.setText("已完成 " + s.completed() + " / " + s.total());
        statsProgress.setMaximum(Math.max(1,s.total()));statsProgress.setValue(s.completed());
        statsCounts.setText("待发送 " + s.waiting() + "    处理中 " + s.processing() + "    异常 " + s.abnormal() + "    待核对 " + s.uncertain());
        statsDetails.setEnabled(s.total()>0);
    }
    void notifyUser(String s){feedback.setText(s);feedback.setToolTipText(s);feedback.setVisible(s!=null&&!s.isBlank());}
    List<Path> draftFiles(){return files;}
    private void detach(Path path){if(!canCompose||!files.contains(path))return;files=files.stream().filter(p->!p.equals(path)).toList();fileSelectionChanged();notifyUser("");input.requestFocusInWindow();}
    boolean addFiles(List<Path> added){
        if(!canCompose||!hasCapacity){notifyUser(!canCompose?"当前不能修改任务草稿，文件未添加。":"本轮任务已满，文件未添加。可先移除一个等待项。");return false;}
        try{var merged=TaskFiles.merge(files,added);if(merged.equals(files)){notifyUser("所选文件已在这条任务中。");return true;}
            files=merged;fileSelectionChanged();notifyUser("");return true;
        }catch(IllegalArgumentException|SecurityException ex){notifyUser(ex instanceof SecurityException?"无法读取所选文件。":ex.getMessage());return false;}
    }
    void clearDraftFiles(){files=List.of();fileSelectionChanged();}
    void restoreDraft(String text,List<Path> restoredFiles){input.setText(java.util.Objects.requireNonNullElse(text,""));files=List.copyOf(restoredFiles);fileSelectionChanged();}
    void onDraftChanged(Runnable listener){draftListener=listener;}
    String stageDraft(SerialQueueState q){var files=draftFiles();String refusal=q.add(input.getText(),files);if(refusal==null){input.setText("");clearDraftFiles();}return refusal;}
    private void fileSelectionChanged(){attachments.showFiles(files);setBatchAllowed(batchAllowed);chooseFiles.setEnabled(canCompose&&hasCapacity&&files.size()<TaskFiles.MAX);revalidate();repaint();draftListener.run();}
    void setBatchAllowed(boolean b){batchAllowed=b;batch.setEnabled(b&&files.isEmpty());batch.setToolTipText(files.isEmpty()?null:"附有文件时，请使用「加入队列」作为一条任务发送。");}
    private void composeChange(){addTask.setEnabled(canCompose&&hasCapacity&&!input.getText().isBlank());draftListener.run();}
    void setCompose(boolean editable,boolean capacity){canCompose=editable;hasCapacity=capacity;input.setEnabled(editable);paste.setEnabled(editable);chooseFiles.setEnabled(editable&&capacity&&files.size()<TaskFiles.MAX);attachments.setEditable(editable);addTask.setToolTipText(capacity?null:"本轮已满，可移除等待项或结束本轮。");composeChange();selection();}
    private void selection(){int i=waiting.getSelectedIndex();up.setEnabled(canCompose&&i>0);down.setEnabled(canCompose&&i>=0&&i+1<model.size());edit.setEnabled(canCompose&&i>=0);remove.setEnabled(canCompose&&i>=0);detail.setEnabled(i>=0);
        for(var b:new JButton[]{up,down,edit,remove,detail})b.setToolTipText(i<0?"先在下方选中一个等待任务":null);}
    void rows(List<SerialQueueState.Row> rows){
        var pending=rows.stream().filter(SerialQueueState.Row::pending).toList();var selected=waiting.getSelectedValue();
        if(!java.util.Collections.list(model.elements()).equals(pending)){model.clear();for(var r:pending){model.addElement(r);if(selected!=null&&selected.id()==r.id())waiting.setSelectedIndex(model.size()-1);}}
        listCards.show(listContainer,pending.isEmpty()?"empty":"list");count.setText(pending.size()+" 项");count.getAccessibleContext().setAccessibleName("等待 "+pending.size()+" 项");selection();
    }
    void showText(String title,String value,boolean offerCopy){var a=text(18,false);a.setFocusable(true);a.setOpaque(true);a.setColumns(52);a.setText(value);a.setCaretPosition(0);var sc=new JScrollPane(a);Object[] options=offerCopy?new Object[]{"复制诊断","关闭"}:new Object[]{"关闭"};int choice=JOptionPane.showOptionDialog(this,sc,title,JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,options,options[options.length-1]);if(offerCopy&&choice==0)com.intellij.openapi.ide.CopyPasteManager.getInstance().setContents(new java.awt.datatransfer.StringSelection(value));}
}
