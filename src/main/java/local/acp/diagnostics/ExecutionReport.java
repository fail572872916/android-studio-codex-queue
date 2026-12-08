package local.acp.diagnostics;

import java.time.LocalDate;
import java.util.*;
import static local.acp.diagnostics.QueueSnapshot.*;

final class ExecutionReport {
    static final String[] HEADINGS={"提交日期","Agent","会话","已调用","流程完成","异常/取消","未确认","有用时的任务","总用时(秒)","平均用时(秒)"};
    static final String[] DISPLAY_HEADINGS={"提交日期","Agent","会话","已调用","流程完成","异常/取消","未确认","有用时的任务","总用时","平均用时"};
    record Group(LocalDate day, NativeAgent agent,String session) {}
    static final class Totals {
        int completed, error, unknown, timed; double ms;
        void add(ProjectReportStore.Sample s) {
            switch(s.outcome()) { case COMPLETED -> completed++; case NATIVE_ERROR -> error++; default -> unknown++; }
            if (s.millis()>=0) { timed++; ms+=s.millis(); }
        }
        int count(){return completed+error+unknown;}
        String[] row(Group g,Map<String,String> titles){return new String[]{g.day.toString(),g.agent.label,ReportSession.label(g.session,titles.get(g.session)),""+count(),""+completed,""+error,""+unknown,""+timed,
                timed==0?"":seconds(ms),timed==0?"":seconds(ms/timed)};}
        String[] displayRow(Group g,Map<String,String> titles){var r=row(g,titles);r[8]=timed==0?"—":duration(ms);r[9]=timed==0?"—":duration(ms/timed);return r;}
    }
    final List<ProjectReportStore.Sample> records;
    final Map<Group,Totals> daily = new LinkedHashMap<>();
    final Totals total=new Totals();
    ExecutionReport(List<ProjectReportStore.Sample> all, LocalDate first, LocalDate last) {
        this(all,first,last,null,null,null);
    }
    ExecutionReport(List<ProjectReportStore.Sample> all, LocalDate first, LocalDate last, NativeAgent agent, String outcome,String session) {
        records=all.stream().filter(s->(agent==null||s.agent()==agent)&&(outcome==null||outcome.equals(s.outcome()))&&(session==null||session.equals(s.session())))
                .filter(s->{var day=s.at().toLocalDate();return (first==null||!day.isBefore(first))&&(last==null||!day.isAfter(last));})
                .sorted(Comparator.comparing((ProjectReportStore.Sample s)->s.at().toLocalDate()).reversed()
                        .thenComparing(s->s.agent().label).thenComparing(s->s.at().toInstant()).thenComparing(ProjectReportStore.Sample::key)).toList();
        for(var s:records){daily.computeIfAbsent(new Group(s.at().toLocalDate(),s.agent(),s.session()),k->new Totals()).add(s);total.add(s);}
    }
    static String seconds(double ms){return String.format(Locale.ROOT,"%.3f",ms/1000);}
    static String duration(double millis){
        long ms=Math.round(millis), hours=ms/3_600_000, minutes=(ms/60_000)%60, remaining=ms%60_000;
        var out=new StringBuilder();
        if(hours>0)out.append(hours).append(" 小时 ");
        if(hours>0||minutes>0)out.append(minutes).append(" 分 ");
        return out.append(String.format(Locale.ROOT,"%.3f 秒",remaining/1000.0)).toString();
    }
    String csv(boolean detail) {return csv(detail,Map.of());}
    String csv(boolean detail,Map<String,String> titles) {
        // Labels containing opt-in titles always start with the fixed 会话 prefix, including in Excel.
        var out=new StringBuilder("\uFEFF");
        if(detail){
            line(out,"统计ID","提交日期","调用时间(含时区)","Agent","会话","轮内编号","执行状态","原生用时(秒)");
            for(var s:records)line(out,s.key().toString(),s.at().toLocalDate().toString(),s.at().toString(),s.agent().label,ReportSession.label(s.session(),titles.get(s.session())),Long.toString(s.number()),
                    COMPLETED.equals(s.outcome())?"流程完成":NATIVE_ERROR.equals(s.outcome())?"异常/取消":"未确认",s.millis()<0?"":seconds(s.millis()));
        }else {line(out,HEADINGS);daily.forEach((g,t)->line(out,t.row(g,titles)));}
        return out.toString();
    }
    private static void line(StringBuilder out,String... cells){
        for(int i=0;i<cells.length;i++){if(i>0)out.append(',');String c=cells[i];
            if(c.indexOf(',')>=0||c.indexOf('"')>=0||c.indexOf('\n')>=0||c.indexOf('\r')>=0)out.append('"').append(c.replace("\"","\"\"")).append('"');else out.append(c);}
        out.append("\r\n");
    }
}
