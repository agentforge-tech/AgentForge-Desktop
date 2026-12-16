package cloud.changlu.agentforge.desktop.modules.preview.middleware;

import cloud.changlu.agentforge.agent.component.middleware.IAgentMiddleware;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.domain.vo.StopResult;
import cloud.changlu.agentforge.desktop.modules.agent.protocal.processor.AgentPreviewProcessor;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.preview.domain.PreviewArtifact;
import cloud.changlu.agentforge.desktop.modules.preview.tool.DesktopPreviewTool;
import cloud.changlu.agentforge.model.chat.message.ToolExecutionRequest;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一收集本轮对话中 preview 工具声明的资源，最终结束前推送一次 preview 事件。
 */
public class DesktopPreviewArtifactMiddleware implements IAgentMiddleware {

    private static final Logger log =
            LoggerFactory.getLogger(DesktopPreviewArtifactMiddleware.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final Set<String> IMAGE_EXTENSIONS = new HashSet<String>(
            Arrays.asList("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg"));
    private static final Set<String> OFFICE_EXTENSIONS = new HashSet<String>(
            Arrays.asList("doc", "docx", "xls", "xlsx", "ppt", "pptx"));
    private static final Set<String> CODE_EXTENSIONS = new HashSet<String>(
            Arrays.asList(
                    "java", "js", "ts", "tsx", "jsx", "vue", "py", "go", "rs", "sh", "sql",
                    "css", "scss", "json", "yaml", "yml", "xml", "html", "htm"));
    private static final Set<String> TEXT_EXTENSIONS = new HashSet<String>(
            Arrays.asList("txt", "log", "csv"));

    private final ServiceStreamingMiddleware streamingMiddleware;
    private final SessionLifecycleMiddleware lifecycleMiddleware;
    private final Map<Object, Map<String, PreviewArtifact>> artifactsByRun =
            new ConcurrentHashMap<Object, Map<String, PreviewArtifact>>();

    public DesktopPreviewArtifactMiddleware(
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware lifecycleMiddleware) {
        this.streamingMiddleware = streamingMiddleware;
        this.lifecycleMiddleware = lifecycleMiddleware;
    }

    @Override
    public String afterToolExecution(
            ToolExecutionRequest request, String result, AgentChatContext context) {
        if (isPreviewTool(request)) {
            collect(request, context);
        }
        return result;
    }

    @Override
    public void onConcurrentToolExecutionComplete(
            ToolExecutionRequest request,
            String toolResult,
            Throwable error,
            AgentChatContext context) {
        if (error == null && isPreviewTool(request)) {
            collect(request, context);
        }
    }

    @Override
    public void onStop(int currentStep, StopResult stopResult, AgentChatContext context) {
        flush(context);
    }

    @Override
    public void onStopWithError(int currentStep, Throwable error, AgentChatContext context) {
        flush(context);
    }

    private boolean isPreviewTool(ToolExecutionRequest request) {
        return request != null && DesktopPreviewTool.TOOL_NAME.equals(request.name());
    }

    private void collect(ToolExecutionRequest request, AgentChatContext context) {
        Object memoryId = context == null ? null : context.getMemoryId();
        if (memoryId == null) {
            return;
        }
        try {
            List<String> paths = parsePaths(request == null ? null : request.arguments());
            if (paths.isEmpty()) {
                return;
            }
            Map<String, PreviewArtifact> bucket = artifactsByRun.get(memoryId);
            if (bucket == null) {
                Map<String, PreviewArtifact> created = new LinkedHashMap<String, PreviewArtifact>();
                Map<String, PreviewArtifact> previous =
                        artifactsByRun.putIfAbsent(memoryId, created);
                bucket = previous == null ? created : previous;
            }
            for (String raw : paths) {
                Path path = DesktopPreviewTool.resolvePath(raw);
                if (path == null || !Files.exists(path)) {
                    continue;
                }
                String key = path.toString();
                synchronized (bucket) {
                    if (bucket.containsKey(key)) {
                        continue;
                    }
                    bucket.put(key, buildArtifact(path));
                }
            }
        } catch (RuntimeException e) {
            log.warn(
                    "收集 preview 产物失败，忽略旁路异常: memoryId={}, error={}",
                    memoryId,
                    e.getMessage());
        }
    }

    private void flush(AgentChatContext context) {
        Object memoryId = context == null ? null : context.getMemoryId();
        if (memoryId == null) {
            return;
        }
        Map<String, PreviewArtifact> bucket = artifactsByRun.remove(memoryId);
        if (bucket == null || bucket.isEmpty()) {
            return;
        }
        List<PreviewArtifact> artifacts;
        synchronized (bucket) {
            artifacts = new ArrayList<PreviewArtifact>(bucket.values());
        }
        if (artifacts.isEmpty()) {
            return;
        }
        for (int i = 0; i < artifacts.size(); i++) {
            artifacts.get(i).setIndex(i);
        }
        try {
            StreamEventResponse event = AgentPreviewProcessor.resourceArtifacts(artifacts);
            streamingMiddleware.publish(memoryId, event);
            lifecycleMiddleware.collectEvent(memoryId, event);
        } catch (RuntimeException e) {
            log.warn("推送 preview 产物事件失败: memoryId={}", memoryId, e);
        }
    }

    private static List<String> parsePaths(String arguments) {
        if (arguments == null || arguments.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(arguments);
            JsonNode pathsNode = root;
            if (root != null && root.isObject()) {
                pathsNode = root.get("paths");
            }
            List<String> result = new ArrayList<String>();
            if (pathsNode == null || pathsNode.isNull()) {
                return result;
            }
            if (pathsNode.isArray()) {
                for (JsonNode item : pathsNode) {
                    if (item != null && item.isTextual()) {
                        String value = item.asText().trim();
                        if (!value.isEmpty()) {
                            result.add(value);
                        }
                    }
                }
            } else if (pathsNode.isTextual()) {
                String value = pathsNode.asText().trim();
                if (!value.isEmpty()) {
                    result.add(value);
                }
            }
            return result;
        } catch (IOException | RuntimeException e) {
            return Collections.emptyList();
        }
    }

    private static PreviewArtifact buildArtifact(Path path) {
        String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        String fileType = fileType(name);
        boolean directory = Files.isDirectory(path);
        PreviewArtifact artifact = new PreviewArtifact();
        artifact.setName(name);
        artifact.setPath(path.toString());
        artifact.setFileType(fileType);
        artifact.setType(resolveType(fileType, directory));
        artifact.setPreviewKind(resolvePreviewKind(fileType, directory));
        artifact.setSize(resolveSize(path, directory));
        return artifact;
    }

    private static long resolveSize(Path path, boolean directory) {
        if (directory) {
            return 0L;
        }
        try {
            return Files.size(path);
        } catch (IOException ignored) {
            return 0L;
        }
    }

    private static String fileType(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String resolveType(String fileType, boolean directory) {
        if (directory) {
            return "folder";
        }
        if (IMAGE_EXTENSIONS.contains(fileType)) {
            return "image";
        }
        if ("pdf".equals(fileType)) {
            return "pdf";
        }
        if ("html".equals(fileType) || "htm".equals(fileType)) {
            return "html";
        }
        if (OFFICE_EXTENSIONS.contains(fileType)
                || CODE_EXTENSIONS.contains(fileType)
                || TEXT_EXTENSIONS.contains(fileType)
                || "md".equals(fileType)
                || "markdown".equals(fileType)) {
            return "document";
        }
        return "file";
    }

    private static String resolvePreviewKind(String fileType, boolean directory) {
        if (directory) {
            return "folder";
        }
        if ("html".equals(fileType) || "htm".equals(fileType)) {
            return "html";
        }
        if ("md".equals(fileType) || "markdown".equals(fileType)) {
            return "markdown";
        }
        if (IMAGE_EXTENSIONS.contains(fileType)) {
            return "image";
        }
        if ("pdf".equals(fileType)) {
            return "pdf";
        }
        if (OFFICE_EXTENSIONS.contains(fileType)) {
            return "office";
        }
        if (TEXT_EXTENSIONS.contains(fileType)) {
            return "text";
        }
        if (CODE_EXTENSIONS.contains(fileType)) {
            return "code";
        }
        return "unknown";
    }
}
