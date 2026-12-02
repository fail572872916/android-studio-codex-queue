package local.acp.diagnostics;

import com.google.studiobot.ui.api.ChatInteractionService;
import com.google.studiobot.ui.api.ConversationTarget;
import kotlin.coroutines.Continuation;
import java.nio.file.*;
import java.util.*;

/** File references (not copies): one immutable ordered selection per task. */
final class TaskFiles {
    static final int MAX=8;
    static final String UNAVAILABLE="附件不存在或不可读，已暂停发送。请恢复文件，或移除该任务后再恢复发送。";
    private TaskFiles(){}
    static List<Path> merge(List<Path> existing,List<Path> added){
        if(added.isEmpty())throw new IllegalArgumentException("请选择文件。");
        var result=new LinkedHashSet<>(existing);
        for(var path:added){
            if(path==null || !path.isAbsolute())throw new IllegalArgumentException("请选择本机文件。");
            var p=path.normalize();
            if(!Files.isRegularFile(p)||!Files.isReadable(p))throw new IllegalArgumentException("有项目不是可读文件，选择未更改。");
            result.add(p);if(result.size()>MAX)throw new IllegalArgumentException("每条任务最多可附 8 个文件，选择未更改。");
        }
        return List.copyOf(result);
    }
    static boolean available(List<Path> files){try{return files.stream().allMatch(p->Files.isRegularFile(p)&&Files.isReadable(p));}catch(SecurityException ex){return false;}}
    static Object submit(ChatInteractionService service,SerialQueueState.Dispatch task,Continuation<Object> cont){
        var target=new ConversationTarget.Existing(task.target());
        if(task.files().isEmpty())return service.submitQueryWithPayloadsInToolWindow(task.prompt(),List.of(),List.of(),target,cont);
        return service.submitQueryInToolWindow(task.prompt(),List.of(),task.files(),target,cont);
    }
}
