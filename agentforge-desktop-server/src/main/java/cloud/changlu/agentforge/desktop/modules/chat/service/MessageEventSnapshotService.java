package cloud.changlu.agentforge.desktop.modules.chat.service;

import cloud.changlu.agentforge.desktop.modules.chat.event.store.MessageEventStore;
import cloud.changlu.agentforge.desktop.modules.chat.event.store.StoredMessageEvent;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.stereotype.Service;

import java.util.Date;

/** 从事件表生成历史接口继续使用的 events JSON 快照。 */
@Service
public class MessageEventSnapshotService {

    private final MessageEventStore eventStore;
    private final AgentSessionMessageMapper messageMapper;
    private final ObjectMapper objectMapper;

    public MessageEventSnapshotService(
            MessageEventStore eventStore,
            AgentSessionMessageMapper messageMapper,
            ObjectMapper objectMapper) {
        this.eventStore = eventStore;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
    }

    public String buildSnapshot(long messageId) {
        ArrayNode array = objectMapper.createArrayNode();
        try {
            for (StoredMessageEvent event : eventStore.readAll(messageId)) {
                ObjectNode node = (ObjectNode) objectMapper.readTree(event.getPayload());
                node.put("eventSeq", event.getEventSeq());
                array.add(node);
            }
            return array.isEmpty() ? null : objectMapper.writeValueAsString(array);
        } catch (Exception e) {
            throw new IllegalStateException("生成消息事件快照失败, messageId=" + messageId, e);
        }
    }

    public String saveSnapshot(long messageId) {
        String json = buildSnapshot(messageId);
        // 未绑定持久化 Sink 的直连请求仍使用生命周期快照。
        if (json != null) messageMapper.updateEvents(messageId, json, formatNow());
        return json;
    }

    private static String formatNow() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }
}
