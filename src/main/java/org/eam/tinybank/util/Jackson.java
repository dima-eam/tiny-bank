package org.eam.tinybank.util;

import java.util.Objects;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import lombok.SneakyThrows;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Encapsulates preconfigured shared instance of {@link JsonMapper}, which doesn't fail on unknown properties.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Jackson {

    public static final JsonMapper MAPPER = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();

    @SneakyThrows
    public static <T> String asString(@NonNull T value) {
        return MAPPER.writeValueAsString(Objects.requireNonNull(value, "Given value is null, can't serialize"));
    }

    @SneakyThrows
    public static <T> T fromString(@NonNull String json, @NonNull Class<T> type) {
        return MAPPER.readValue(json, type);
    }

}