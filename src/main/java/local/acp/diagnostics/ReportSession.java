package local.acp.diagnostics;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;

/** An analytics key only. Never pass this value to a conversation or submission API. */
final class ReportSession {
    static final String UNKNOWN="unrecorded";
    private static final Pattern KEY=Pattern.compile("[0-9a-f]{32}");
    static String key(String nativeId) {
        if(nativeId==null||nativeId.isBlank())return UNKNOWN;
        try {
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(("codex-queue:report-session:v1\0"+nativeId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash,0,16);
        } catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static String canonical(String saved){return saved!=null&&KEY.matcher(saved).matches()?saved:UNKNOWN;}
    static String label(String key,String title) {
        if(UNKNOWN.equals(key))return "未记录会话";
        String code=key.substring(0,12).toUpperCase(Locale.ROOT);
        return title==null||title.isBlank()?"会话 "+code:"会话："+title+" · "+code;
    }
    static String cleanTitle(String title) {
        if(title==null)return "";
        var out=new StringBuilder();
        title.codePoints().limit(64).forEach(c->out.appendCodePoint(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||c==0x2028||c==0x2029?' ':c));
        return out.toString().strip();
    }
}
