package local.acp.diagnostics;

import java.nio.file.*;
import java.time.OffsetDateTime;
import java.util.*;
import static local.acp.diagnostics.QueueSnapshot.*;

/** Regenerate the offline demo using the shipped renderer. All rows are synthetic. */
public final class ReportExample {
    public static void main(String[] args) throws Exception {
        var all=new ArrayList<ProjectReportStore.Sample>();var base=OffsetDateTime.parse("2026-12-01T09:12:00+08:00");
        String login=ReportSession.key("demo-login"),build=ReportSession.key("demo-build"),ui=ReportSession.key("demo-ui");
        for(int day=0;day<4;day++)for(int n=1;n<=new int[]{7,12,5,8}[day];n++){
            var agent=(n+day)%3==0?NativeAgent.BUILT_IN:NativeAgent.CODEX;
            var status=n%7==0?UNCERTAIN:n%5==0?NATIVE_ERROR:COMPLETED;
            all.add(new ProjectReportStore.Sample(new UUID(day,n),base.plusDays(day).plusMinutes(n*23L),agent,n,status,
                    UNCERTAIN.equals(status)?-1:(day+1)*1901L+n*3127L,agent==NativeAgent.BUILT_IN?build:n%2==0?login:ui));
        }
        Files.writeString(Path.of(args[0]),HtmlReport.render(new ExecutionReport(all,null,null),true,Map.of(login,"登录流程排查",build,"构建与测试",ui,"设置页改版")));
    }
}
