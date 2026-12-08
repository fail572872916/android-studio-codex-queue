package local.acp.diagnostics;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.Locale;
import java.util.Map;
import java.util.ArrayList;
import java.util.Comparator;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Read-only project report; opening, filtering or exporting never arms the queue. */
final class ReportPanel extends JPanel {
    private final ProjectReportStore store;
    private final JTextField from=new JTextField(10), to=new JTextField(10);
    private final JComboBox<String> agents=new JComboBox<>(), results=new JComboBox<>(new String[]{"全部结果","流程完成","异常 / 取消","未确认"});
    private record SessionOption(String key,String label){@Override public String toString(){return label;}}
    private final JComboBox<SessionOption> sessions=new JComboBox<>();
    private final Map<String,String> titles;
    private final String pinnedKey;
    private boolean updatingSessions;
    private final JCheckBox exportTitles=new JCheckBox("导出时包含会话标题",false);
    private final JLabel summary=new JLabel();
    private final JTable table=new JTable();
    private final JButton web=new JButton("导出网页报表…"), detail=new JButton("导出任务明细 CSV…"), daily=new JButton("导出每日汇总 CSV…");
    private enum Format {
        HTML("网页报表","report-",".html"), DAILY("每日汇总","daily-",".csv"), DETAIL("任务明细","tasks-",".csv");
        final String title, prefix, extension;
        Format(String title,String prefix,String extension){this.title=title;this.prefix=prefix;this.extension=extension;}
    }
    private ExecutionReport report;

    ReportPanel(ProjectReportStore store,Map<String,String> titles,String pinnedKey) {
        super(new BorderLayout(0,8));this.store=store;this.titles=Map.copyOf(titles);this.pinnedKey=pinnedKey;
        var ranges=new JComboBox<>(new String[]{"近 7 天","今天","近 30 天","全部","自定义"});
        var refresh=new JButton("查询 / 刷新");var filters=new JPanel(new FlowLayout(FlowLayout.LEADING,4,0));
        filters.add(ranges);filters.add(new JLabel("从"));filters.add(from);filters.add(new JLabel("至"));filters.add(to);
        agents.addItem("全部 Agent");for(var a:NativeAgent.values())agents.addItem(a.label);
        agents.getAccessibleContext().setAccessibleName("筛选 Agent");results.getAccessibleContext().setAccessibleName("筛选执行结果");
        sessions.getAccessibleContext().setAccessibleName("筛选会话");sessions.setPrototypeDisplayValue(new SessionOption(null,"本轮锁定 · 会话：登录重构 · 0123456789AB"));
        var facets=new JPanel(new FlowLayout(FlowLayout.LEADING,4,0));facets.add(agents);facets.add(sessions);facets.add(results);facets.add(refresh);
        from.getAccessibleContext().setAccessibleName("起始日期 yyyy-MM-dd");to.getAccessibleContext().setAccessibleName("结束日期 yyyy-MM-dd");
        var top=new JPanel(new BorderLayout(0,7));top.add(filters,BorderLayout.NORTH);top.add(facets);top.add(summary,BorderLayout.SOUTH);add(top,BorderLayout.NORTH);
        table.setFillsViewportHeight(true);table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);table.setPreferredScrollableViewportSize(new Dimension(900,210));
        table.getAccessibleContext().setAccessibleName("按日期、Agent 和会话分组的项目报表");add(new JScrollPane(table));
        exportTitles.setToolTipText("默认只导出会话代号；勾选会将 IDE 已加载的标题写入所选导出文件");
        var buttons=new JPanel(new FlowLayout(FlowLayout.TRAILING,4,0));buttons.add(exportTitles);buttons.add(web);buttons.add(daily);buttons.add(detail);
        web.setToolTipText("仅导出当前筛选的任务，可在浏览器中继续按会话、日期、Agent 和结果筛选");
        var bottom=new JPanel(new BorderLayout(0,6));bottom.add(new JLabel("连续 7 天未在 IDE 查看项目报表会清空统计缓存。已导出的文件保留。"),BorderLayout.NORTH);
        bottom.add(buttons);add(bottom,BorderLayout.SOUTH);
        Runnable applyRange=()->{
            int i=ranges.getSelectedIndex();var today=LocalDate.now();from.setEditable(i==4);to.setEditable(i==4);
            if(i!=4){from.setText(i==3?"":today.minusDays(i==0?6:i==2?29:0).toString());to.setText(i==3?"":today.toString());} refresh();
        };
        ranges.addActionListener(e->applyRange.run());refresh.addActionListener(e->applyRange.run());
        agents.addActionListener(e->refresh());results.addActionListener(e->refresh());
        sessions.addActionListener(e->{if(!updatingSessions)refresh();});
        web.addActionListener(e->export(Format.HTML));detail.addActionListener(e->export(Format.DETAIL));daily.addActionListener(e->export(Format.DAILY));applyRange.run();
    }
    void open(Component parent){JOptionPane.showMessageDialog(parent,this,"项目执行报表",JOptionPane.PLAIN_MESSAGE);}
    private String selectedSession(){var item=(SessionOption)sessions.getSelectedItem();return item==null?null:item.key;}
    private void updateSessions(java.util.List<ProjectReportStore.Sample> rows){
        var selected=selectedSession();var options=new ArrayList<SessionOption>();options.add(new SessionOption(null,"全部会话"));
        var keys=new java.util.LinkedHashSet<String>();
        rows.stream().sorted(Comparator.comparing((ProjectReportStore.Sample s)->s.at().toInstant()).reversed()).forEach(r->keys.add(r.session()));
        // Keep an expired choice empty; never silently widen a one-session export to all sessions.
        if(selected!=null)keys.add(selected);
        for(var k:keys){var label=ReportSession.label(k,titles.get(k));options.add(new SessionOption(k,k.equals(pinnedKey)?"本轮锁定 · "+label:label));}
        boolean same=sessions.getItemCount()==options.size();for(int i=0;same&&i<options.size();i++)same=options.get(i).equals(sessions.getItemAt(i));
        if(!same){updatingSessions=true;try{sessions.setModel(new DefaultComboBoxModel<>(options.toArray(SessionOption[]::new)));
            if(selected!=null)for(var option:options)if(selected.equals(option.key))sessions.setSelectedItem(option);
        }finally{updatingSessions=false;}}
    }
    private boolean refresh(){
        try {
            LocalDate first=from.getText().isBlank()?null:LocalDate.parse(from.getText().strip());
            LocalDate last=to.getText().isBlank()?null:LocalDate.parse(to.getText().strip());
            if(first!=null&&last!=null&&first.isAfter(last))throw new DateTimeException("reversed");
            var agent=agents.getSelectedIndex()==0?null:NativeAgent.values()[agents.getSelectedIndex()-1];
            String outcome=switch(results.getSelectedIndex()){case 1->QueueSnapshot.COMPLETED;case 2->QueueSnapshot.NATIVE_ERROR;case 3->QueueSnapshot.UNCERTAIN;default->null;};
            var samples=store.view();updateSessions(samples);report=new ExecutionReport(samples,first,last,agent,outcome,selectedSession());
        } catch (DateTimeException ex) {
            summary.setText("请输入 yyyy-MM-dd，起始日期不能晚于结束日期。");report=null;
        }
        var model=new DefaultTableModel(ExecutionReport.DISPLAY_HEADINGS,0){@Override public boolean isCellEditable(int r,int c){return false;}};
        if(report!=null){
            report.daily.forEach((g,t)->model.addRow(t.displayRow(g,titles)));var t=report.total;
            summary.setText(t.count()==0?"没有匹配的调用记录。可放宽筛选条件，或在后续任务执行后刷新。":
                    "已调用 "+t.count()+"     流程完成 "+t.completed+"     异常/取消 "+t.error+"     未确认 "+t.unknown+"     平均原生用时 "+(t.timed==0?"—":ExecutionReport.duration(t.ms/t.timed)));
        }
        table.setModel(model);table.getColumnModel().getColumn(2).setPreferredWidth(185);
        var metrics=table.getFontMetrics(table.getFont());
        for(int col:new int[]{0,8,9}){
            int width=metrics.stringWidth(model.getColumnName(col));
            for(int row=0;row<model.getRowCount();row++)width=Math.max(width,metrics.stringWidth(model.getValueAt(row,col).toString()));
            table.getColumnModel().getColumn(col).setPreferredWidth(width+16);
        }
        boolean any=report!=null&&!report.records.isEmpty();web.setEnabled(any);detail.setEnabled(any);daily.setEnabled(any);exportTitles.setEnabled(any&&report.records.stream().anyMatch(r->titles.containsKey(r.session())));return any;
    }
    private void export(Format format){
        if(!refresh())return;
        var chosen=report;Map<String,String> exportNames=exportTitles.isSelected()?titles:Map.of();var chooser=new JFileChooser();chooser.setDialogTitle("导出"+format.title);
        chooser.setSelectedFile(new java.io.File("codex-queue-"+format.prefix+LocalDate.now()+format.extension));
        if(chooser.showSaveDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        var path=chooser.getSelectedFile().toPath().toAbsolutePath();
        final Path target=path.toString().toLowerCase(Locale.ROOT).endsWith(format.extension)?path:path.resolveSibling(path.getFileName()+format.extension);
        new SwingWorker<Void,Void>(){
            protected Void doInBackground() throws Exception {
                Path temp=Files.createTempFile(target.getParent(),".codex-queue-",".tmp");
                try {Files.writeString(temp,format==Format.HTML?HtmlReport.render(chosen,false,exportNames):chosen.csv(format==Format.DETAIL,exportNames),StandardCharsets.UTF_8);Files.move(temp,target);}
                finally {Files.deleteIfExists(temp);} return null;
            }
            protected void done(){try{get();}
                catch(Exception ex){JOptionPane.showMessageDialog(ReportPanel.this,ex.getCause() instanceof FileAlreadyExistsException?"文件已存在，请选择新文件名。":"导出失败，请检查目录和写入权限。","未导出",JOptionPane.WARNING_MESSAGE);return;}
                if(format!=Format.HTML)JOptionPane.showMessageDialog(ReportPanel.this,"已导出："+target);
                else if(JOptionPane.showOptionDialog(ReportPanel.this,"已保存："+target,"网页报表",JOptionPane.DEFAULT_OPTION,JOptionPane.INFORMATION_MESSAGE,null,new String[]{"打开网页","关闭"},"打开网页")==0)
                    com.intellij.ide.BrowserUtil.browse(target);
            }
        }.execute();
    }
}
