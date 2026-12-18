package cloud.changlu.agentforge.desktop.modules.session.title;

import cloud.changlu.agentforge.desktop.modules.session.util.SessionTitleUtil;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** 标题模型输出的确定性清洗与质量门禁。 */
public final class SessionTitleCleaner {

    private static final Set<String> VAGUE_TITLES =
            new HashSet<String>(
                    Arrays.asList("新会话", "新任务", "分析问题", "处理任务", "帮助用户", "回答问题", "完成任务", "分析文件"));

    private SessionTitleCleaner() {}

    public static String clean(String value) {
        if (value == null) {
            return "";
        }
        String result = value.trim();
        result = result.replaceAll("^```(?:json|text)?\\s*", "");
        result = result.replaceAll("\\s*```$", "");
        result = result.replaceAll("^(标题|title)\\s*[:：-]\\s*", "");
        result = result.replaceAll("[\\r\\n]+.*$", "");
        result = result.replaceAll("^[\\\"'“”‘’]+|[\\\"'“”‘’]+$", "");
        result = result.replaceAll("[。！？!?；;,.，、:：]+$", "");
        result = result.replaceAll("\\s+", " ").trim();
        if (result.isEmpty()) {
            return "";
        }
        int count = result.codePointCount(0, result.length());
        if (count > SessionTitleUtil.TITLE_MAX_LENGTH) {
            result =
                    result.substring(
                            0, result.offsetByCodePoints(0, SessionTitleUtil.TITLE_MAX_LENGTH));
        }
        return result;
    }

    public static boolean isValid(String value) {
        if (value == null || value.trim().isEmpty()) {
            return false;
        }
        String normalized = value.trim();
        int count = normalized.codePointCount(0, normalized.length());
        return count >= 2
                && count <= SessionTitleUtil.TITLE_MAX_LENGTH
                && !VAGUE_TITLES.contains(normalized)
                && !normalized.matches("^(用户|我|你|请).*");
    }
}
