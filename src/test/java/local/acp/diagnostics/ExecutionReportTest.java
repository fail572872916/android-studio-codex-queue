package local.acp.diagnostics;

import com.intellij.util.xmlb.XmlSerializer;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ExecutionReportTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static QueueSnapshot snap(SerialQueueState q){return q.snapshot("private draft",List.of(),true,true);}
    static SerialQueueState queue(){return new SerialQueueState(new AtomicBoolean());}
    static SingleSubmissionState.Guard guard(NativeAgent a){return new SingleSubmissionState.Guard(true,true,true,true,"private-room","private-room",a.id,a.id,"READY",true);}
    public static void main(String[] args) throws Exception {
        check(ExecutionReport.duration(5943964).equals("1 小时 39 分 3.964 秒") && ExecutionReport.duration(1188793).equals("19 分 48.793 秒"),"long durations use hours, minutes and precise seconds");
        check(ExecutionReport.duration(0).equals("0.000 秒") && ExecutionReport.duration(59999.6).equals("1 分 0.000 秒") && ExecutionReport.duration(3600000).equals("1 小时 0 分 0.000 秒"),"zero and rounding boundaries stay correct");
        long t=SerialQueueState.QUIET_NANOS; var store=new ProjectReportStore();var a=queue();var b=queue();
        var g=guard(NativeAgent.CODEX);a.add("private A");a.add("private unsent");a.begin(g);a.takeNext(g,0);var d=a.takeNext(g,t);
        store.observe(snap(a));check(store.samples().isEmpty(),"reservation or staged work must not count");
        a.invoked(d);var invoking=snap(a);store.observe(invoking);store.observe(invoking);
        check(store.samples().size()==1,"one row at the invocation checkpoint, not per poll");
        a.apiSuccess(d,"private-room");a.started(d,"private-room",10);a.finished(d,"private-room",false,1_500_000_010);a.takeNext(g,2*t);a.takeNext(g,3*t);
        var finalA=snap(a);store.observe(finalA);store.observe(invoking);store.observe(snap(SerialQueueState.restore(finalA)));store.observe(snap(queue()));
        check(store.samples().getFirst().outcome().equals(QueueSnapshot.COMPLETED),"ending round, stale save or recovery cannot erase or downgrade history");
        g=guard(NativeAgent.BUILT_IN);b.add("private B");b.begin(g);b.takeNext(g,0);var e=b.takeNext(g,t);b.invoked(e);b.started(e,"private-room",0);b.finished(e,"private-room",true,0);store.observe(snap(b));
        check(store.samples().size()==2,"task #1 of a second round is a distinct execution");
        var saved=store.getState();saved.entries.get(0).at="2026-12-01T23:59:59-08:00";saved.entries.get(1).at="2026-12-02T00:01:00+08:00";
        var third=new ProjectReportStore.Entry();third.key=java.util.UUID.randomUUID().toString();third.at=saved.entries.get(0).at;third.number=2;third.agent=NativeAgent.CODEX.id;third.outcome=QueueSnapshot.UNCERTAIN;saved.entries.add(third);
        var xml=XmlSerializer.serialize(saved);var reopened=new ProjectReportStore();reopened.loadState(XmlSerializer.deserialize(xml,ProjectReportStore.Data.class));
        var legacy=invoking.copy();legacy.tasks.getFirst().reportId="";reopened.observe(legacy);
        var daily=new ExecutionReport(reopened.samples(),LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-01"));
        check(daily.total.count()==2 && daily.total.completed==1 && daily.total.unknown==1 && daily.total.timed==1,"submission-local day and filter include the correct rows, unknown times excluded");
        var room=ReportSession.key("private-room");
        check(daily.csv(false).contains("2026-12-01,Codex ACP,"+ReportSession.label(room,null)+",1,1,0,0,1,1.500,1.500\r\n") && daily.csv(false).contains("未记录会话,1,0,0,1"),"daily counts split by session, preserving rc6 unassigned calls");
        var all=new ExecutionReport(reopened.samples(),null,null);var details=all.csv(true);
        check(all.total.count()==3 && all.total.error==1 && all.total.timed==2 && all.daily.size()==3,"session, error and zero duration survive workspace XML");
        check(details.startsWith("\uFEFF") && details.lines().count()==4 && !details.contains("private") && details.contains("未确认,\r\n") && details.contains("异常/取消,0.000\r\n"),"filtered detail CSV: no private text, missing is blank, zero is numeric");
        var html=HtmlReport.render(daily,false);String payload=html.split("id=\"data\">",2)[1].split("</script>",2)[0];
        check(payload.lines().count()==2 && !payload.contains("2026-12-02") && payload.contains("\tdone\t1500") && payload.contains("\tunknown\t-1"),"HTML embeds only filtered samples, preserving missing timing");
        check(!html.contains("private") && !html.contains("{{") && !html.contains(third.key) && html.contains("导出快照"),"standalone report omits identifiers and task content");
        var subset=new ExecutionReport(reopened.samples(),null,null,NativeAgent.BUILT_IN,QueueSnapshot.NATIVE_ERROR,room);
        check(subset.total.count()==1 && !HtmlReport.render(subset,false).contains("Codex ACP") && !subset.csv(true).contains("Codex ACP"),"pre-export filters exclude unrelated rows from both file formats");
        // Another session on the *same* Agent. Replaying the old queue checkpoint cannot move calls to it.
        var c=queue();String otherId="different-private-room",other=ReportSession.key(otherId);
        var otherGuard=new SingleSubmissionState.Guard(true,true,true,true,otherId,otherId,g.hostAgent(),g.metadataAgent(),"READY",true);
        c.add("private C");c.begin(otherGuard);c.takeNext(otherGuard,0);c.invoked(c.takeNext(otherGuard,t));reopened.observe(snap(c));
        var old=snap(SerialQueueState.restore(invoking));check(room.equals(old.tasks.getFirst().reportSession),"checkpoint carries the anonymized original dispatch target");
        reopened.observe(old);
        var single=new ExecutionReport(reopened.samples(),null,null,null,null,room);var separate=new ExecutionReport(reopened.samples(),null,null,null,null,other);
        check(single.total.count()==2 && separate.total.count()==1 && new ExecutionReport(reopened.samples(),null,null,null,null,ReportSession.UNKNOWN).total.count()==1,"same room across rounds aggregates, distinct room and legacy stay separate");
        String name="=SUM(1,2) \"研发\" </script>";var titles=java.util.Map.of(room,name,other,"other title");
        String namedHtml=HtmlReport.render(single,false,titles), namedCsv=single.csv(true,titles);
        var b64=java.util.Base64.getEncoder();String encoded=b64.encodeToString(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(namedHtml.contains(encoded)&&!namedHtml.contains(name)&&!namedHtml.contains(other)&&!namedHtml.contains(b64.encodeToString("other title".getBytes())),"named export encodes titles as data and omits other sessions and their titles");
        check(!HtmlReport.render(single,false).contains(encoded)&&!single.csv(true).contains("研发")&&namedCsv.contains("\"会话：=SUM(1,2) \"\"研发\"\""),"titles off by default; CSV uses a fixed prefix and quotes optional labels");
        check(!single.csv(true).contains("private-room")&&!namedHtml.contains("private-room"),"raw conversation IDs never exported");
        System.out.println("ExecutionReportTest: checkpoint attribution, xml recovery, legacy buckets, session filters and scoped HTML/CSV exports passed");
    }
}
