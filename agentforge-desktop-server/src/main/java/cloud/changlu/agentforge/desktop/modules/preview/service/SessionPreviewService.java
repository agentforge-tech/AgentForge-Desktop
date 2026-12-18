package cloud.changlu.agentforge.desktop.modules.preview.service;

import cloud.changlu.agentforge.desktop.modules.preview.dao.SessionPreviewMapper;
import cloud.changlu.agentforge.desktop.modules.preview.domain.SessionPreviewPojo;
import cloud.changlu.agentforge.desktop.modules.preview.domain.vo.SessionPreviewVo;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class SessionPreviewService {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_TAB_ITEMS = 20;

    private final SessionPreviewMapper previewMapper;
    private final AgentSessionMapper sessionMapper;
    private final ObjectMapper objectMapper;

    public SessionPreviewService(
            SessionPreviewMapper previewMapper,
            AgentSessionMapper sessionMapper,
            ObjectMapper objectMapper) {
        this.previewMapper = previewMapper;
        this.sessionMapper = sessionMapper;
        this.objectMapper = objectMapper;
    }

    public SessionPreviewVo query(String sessionId) {
        String id = requireSessionId(sessionId);
        requireSession(id);
        SessionPreviewPojo pojo = previewMapper.selectBySessionId(id);
        if (pojo == null
                || pojo.getPreviewContent() == null
                || pojo.getPreviewContent().trim().isEmpty()) {
            return new SessionPreviewVo(id, defaultContent());
        }
        try {
            JsonNode parsed = objectMapper.readTree(pojo.getPreviewContent());
            return new SessionPreviewVo(id, normalize(parsed));
        } catch (Exception ignored) {
            return new SessionPreviewVo(id, defaultContent());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean upsert(String sessionId, JsonNode previewContent) {
        String id = requireSessionId(sessionId);
        requireSession(id);
        ObjectNode normalized = normalize(previewContent);
        String content;
        try {
            content = objectMapper.writeValueAsString(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("预览状态序列化失败");
        }
        String now = LocalDateTime.now().format(FORMATTER);
        SessionPreviewPojo existing = previewMapper.selectBySessionId(id);
        if (existing == null) {
            SessionPreviewPojo pojo = new SessionPreviewPojo();
            pojo.setSessionId(id);
            pojo.setPreviewContent(content);
            pojo.setCreateTime(now);
            pojo.setModifyTime(now);
            previewMapper.insert(pojo);
            return true;
        }
        previewMapper.updateContentById(existing.getId(), content, now);
        return true;
    }

    private String requireSessionId(String sessionId) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return sessionId.trim();
    }

    private void requireSession(String sessionId) {
        if (sessionMapper.selectBySessionId(sessionId) == null) {
            throw new IllegalArgumentException("会话不存在: " + sessionId);
        }
    }

    private ObjectNode defaultContent() {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("isOpen", false);
        root.set("tabItems", objectMapper.createArrayNode());
        return root;
    }

    private ObjectNode normalize(JsonNode source) {
        ObjectNode result = objectMapper.createObjectNode();
        if (source == null || !source.isObject()) {
            return defaultContent();
        }
        JsonNode isOpen = source.get("isOpen");
        result.put("isOpen", isOpen != null && isOpen.asBoolean(false));
        ArrayNode tabs = objectMapper.createArrayNode();
        JsonNode rawTabs = source.get("tabItems");
        if (rawTabs != null && rawTabs.isArray()) {
            List<JsonNode> items = new ArrayList<JsonNode>();
            for (JsonNode item : rawTabs) {
                if (item != null && item.isObject() && items.size() < MAX_TAB_ITEMS) {
                    items.add(item);
                }
            }
            boolean hasActive = false;
            for (int i = 0; i < items.size(); i++) {
                JsonNode item = items.get(i);
                ObjectNode tab = objectMapper.createObjectNode();
                JsonNode rawIndex = item.get("index");
                int index = rawIndex != null && rawIndex.canConvertToInt() ? rawIndex.asInt() : i;
                tab.put("index", index);
                tab.put("name", textValue(item.get("name")));
                tab.put("path", textValue(item.get("path")));
                boolean active = item.path("isActive").asBoolean(false);
                if (active) hasActive = true;
                tab.put("isActive", active);
                tabs.add(tab);
            }
            if (!hasActive && tabs.size() > 0) {
                ((ObjectNode) tabs.get(0)).put("isActive", true);
            }
        }
        result.set("tabItems", tabs);
        return result;
    }

    private static String textValue(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }
}
