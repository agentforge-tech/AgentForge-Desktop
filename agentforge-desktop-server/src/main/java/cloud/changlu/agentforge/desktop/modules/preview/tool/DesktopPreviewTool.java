package cloud.changlu.agentforge.desktop.modules.preview.tool;

import cloud.changlu.agentforge.model.tool.P;
import cloud.changlu.agentforge.model.tool.Tool;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 声明需要展示给用户的资源产物，只做路径校验与登记，不读取文件内容。
 */
public final class DesktopPreviewTool {

    public static final String TOOL_NAME = "preview";

    private static final int MAX_PATHS = 20;

    @Tool(
            name = TOOL_NAME,
            value =
                    "Declare local resource files that should be shown to the user in the preview panel. "
                            + "Use this for files you created or modified for the user's request. "
                            + "Pass local absolute paths. "
                            + "Do not paste the arguments or return value into the final answer.")
    public String preview(
            @P(
                            name = "paths",
                            description =
                                    "List of 1 to 20 local absolute file paths to preview, for example [\"/workspace/demo.html\"]")
                    List<String> paths) {
        List<String> rawPaths = paths == null ? Collections.<String>emptyList() : paths;
        if (rawPaths.isEmpty()) {
            throw new IllegalArgumentException("paths 不能为空");
        }
        if (rawPaths.size() > MAX_PATHS) {
            throw new IllegalArgumentException("一次最多预览 " + MAX_PATHS + " 个资源");
        }
        Set<String> normalized = new LinkedHashSet<String>();
        for (String raw : rawPaths) {
            Path resolved = resolvePath(raw);
            if (resolved == null) {
                throw new IllegalArgumentException("资源路径无效: " + raw);
            }
            if (!java.nio.file.Files.exists(resolved)) {
                throw new IllegalArgumentException("资源不存在: " + resolved);
            }
            normalized.add(resolved.toString());
        }
        return "Preview registered: " + normalized.size() + " resource(s)";
    }

    /** 将工具入参中的路径规范化为绝对路径，不限制工作空间范围。 */
    public static Path resolvePath(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            if (value.startsWith("file://")) {
                return Paths.get(URI.create(value)).toAbsolutePath().normalize();
            }
            if (value.equals("~") || value.startsWith("~/")) {
                value = System.getProperty("user.home", "") + value.substring(1);
            }
            return Paths.get(value).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String appendSystemPrompt(String basePrompt) {
        String base = basePrompt == null ? "" : basePrompt;
        return base
                + "\n\n# 资源产物预览（preview）\n"
                + "当用户的问题意图是让你创建、生成或修改可展示的资源文件（如 HTML、Markdown、图片、PDF、代码/文本等）时：\n"
                + "1. 完成文件写入后，调用 preview 工具，paths 传入需要展示给用户的资源路径（支持一次传多个）；\n"
                + "2. 无需将 preview 的入参或结果值放到最终回答中，正常回答即可；\n"
                + "3. 不要在回答中堆积大段文件路径或工具返回值，用户会从底部产物栏和预览面板查看；\n"
                + "4. 仅对确实需要向用户展示的最终资源调用 preview，不要对临时中间文件或无关文件调用；\n"
                + "5. 简单知识问答、无需产物的任务不要调用 preview。";
    }
}
