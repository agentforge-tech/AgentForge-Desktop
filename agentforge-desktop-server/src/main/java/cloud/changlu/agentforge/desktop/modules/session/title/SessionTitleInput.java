package cloud.changlu.agentforge.desktop.modules.session.title;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 传给标题模型的脱敏输入，只保留任务语义和资源/Skill 名称。 */
public final class SessionTitleInput {

    private final String userText;
    private final List<String> skillNames;
    private final List<String> resourceNames;

    public SessionTitleInput(
            String userText, List<String> skillNames, List<String> resourceNames) {
        this.userText = userText == null ? "" : userText.trim();
        this.skillNames = immutableCopy(skillNames);
        this.resourceNames = immutableCopy(resourceNames);
    }

    public String getUserText() {
        return userText;
    }

    public List<String> getSkillNames() {
        return skillNames;
    }

    public List<String> getResourceNames() {
        return resourceNames;
    }

    public boolean isEmpty() {
        return userText.isEmpty() && skillNames.isEmpty() && resourceNames.isEmpty();
    }

    /** 使用边界标签降低原始用户文本对标题生成规则的干扰。 */
    public String render() {
        StringBuilder rendered = new StringBuilder();
        rendered.append("<user_task>\n").append(userText).append("\n</user_task>");
        if (!skillNames.isEmpty() || !resourceNames.isEmpty()) {
            rendered.append("\n<context>\n");
            if (!skillNames.isEmpty()) {
                rendered.append("使用 Skill：").append(join(skillNames)).append("\n");
            }
            if (!resourceNames.isEmpty()) {
                rendered.append("涉及资源：").append(join(resourceNames)).append("\n");
            }
            rendered.append("</context>");
        }
        return rendered.toString();
    }

    private static List<String> immutableCopy(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<String>(values));
    }

    private static String join(List<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) {
                result.append("、");
            }
            result.append(value);
        }
        return result.toString();
    }
}
