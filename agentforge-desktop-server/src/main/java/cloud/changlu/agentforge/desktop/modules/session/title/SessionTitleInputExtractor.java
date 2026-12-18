package cloud.changlu.agentforge.desktop.modules.session.title;

import cloud.changlu.agentforge.desktop.modules.resource.domain.ResolvedResource;

import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从对话请求中提取标题所需的最小语义，避免把本地绝对路径交给模型。 */
@Component
public class SessionTitleInputExtractor {

    private static final int MAX_USER_TEXT_CODE_POINTS = 1500;
    private static final int MAX_CONTEXT_ITEMS = 5;
    private static final Pattern SKILL_PATTERN =
            Pattern.compile("\\[\\[agentforge-skill:([^:\\]]+):([^\\]]+)\\]\\]");

    public SessionTitleInput extract(
            String displayMessage, String rawMessage, List<ResolvedResource> resources) {
        String userText = normalize(displayMessage, MAX_USER_TEXT_CODE_POINTS);
        Set<String> skills = new LinkedHashSet<String>();
        if (rawMessage != null) {
            Matcher matcher = SKILL_PATTERN.matcher(rawMessage);
            while (matcher.find() && skills.size() < MAX_CONTEXT_ITEMS) {
                String name = normalize(decode(matcher.group(1)), 80);
                if (!name.isEmpty()) {
                    skills.add(name);
                }
            }
        }

        Set<String> resourceNames = new LinkedHashSet<String>();
        if (resources != null) {
            for (ResolvedResource resource : resources) {
                if (resourceNames.size() >= MAX_CONTEXT_ITEMS || resource == null) {
                    break;
                }
                Path path = resource.getPath();
                String rawName =
                        path == null || path.getFileName() == null
                                ? resource.getName()
                                : path.getFileName().toString();
                String name = normalize(rawName, 120);
                if (!name.isEmpty()) {
                    resourceNames.add(name);
                }
            }
        }
        return new SessionTitleInput(
                userText, new ArrayList<String>(skills), new ArrayList<String>(resourceNames));
    }

    private static String normalize(String value, int maxCodePoints) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return "";
        }
        int count = normalized.codePointCount(0, normalized.length());
        if (count <= maxCodePoints) {
            return normalized;
        }
        return normalized.substring(0, normalized.offsetByCodePoints(0, maxCodePoints));
    }

    private static String decode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException ignored) {
            return value;
        } catch (IllegalArgumentException ignored) {
            return value;
        }
    }
}
