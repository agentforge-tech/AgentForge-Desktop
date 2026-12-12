package cloud.changlu.agentforge.desktop.modules.model.domain;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum ModelSource {
    LOCAL,
    PLATFORM;

    @JsonCreator
    public static ModelSource fromValue(String value) {
        return PLATFORM.name().equals(value) ? PLATFORM : LOCAL;
    }
}
