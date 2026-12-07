package local.acp.diagnostics;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class HtmlReport {
    static String render(ExecutionReport report, boolean example) throws IOException {
        return render(report,example,Map.of());
    }
    static String render(ExecutionReport report, boolean example,Map<String,String> titles) throws IOException {
        String template;
        try (var in=HtmlReport.class.getResourceAsStream("/reports/execution.html")) {
            if(in==null)throw new FileNotFoundException("reports/execution.html");
            template=new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
        // Never write a title as markup or JS. Only include titles of sessions actually exported.
        var names=new StringBuilder();
        report.records.stream().map(ProjectReportStore.Sample::session).distinct().forEach(k->{
            String title=titles.get(k);
            if(!ReportSession.UNKNOWN.equals(k)&&title!=null&&!title.isBlank())names.append(k).append('\t')
                .append(Base64.getEncoder().encodeToString(title.getBytes(StandardCharsets.UTF_8))).append('\n');
        });
        var rows=new StringBuilder();
        for(var s:report.records)rows.append(s.at().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)).append('\t')
                .append(s.agent().label).append('\t').append(s.number()).append('\t')
                .append(QueueSnapshot.COMPLETED.equals(s.outcome())?"done":QueueSnapshot.NATIVE_ERROR.equals(s.outcome())?"error":"unknown")
                .append('\t').append(s.millis()).append('\t').append(s.session()).append('\n');
        return template.replace("{{SOURCE}}",example?"演示数据":"导出快照").replace("{{ROWS}}",rows).replace("{{TITLES}}",names);
    }
}
