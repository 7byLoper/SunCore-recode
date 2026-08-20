package ru.loper.suncore.api.itemstack.parser;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * Общие помощники разбора «сырых» значений из конфигурации предметов.
 * YAML отдаёт секции как {@code Map<?, ?>}, а типы значений зависят от того,
 * как их записал пользователь, поэтому все геттеры мягкие.
 */
@UtilityClass
public class ConfigValues {

    public @Nullable String string(Map<?, ?> map, String key, @Nullable String defaultValue) {
        Object value = map.get(key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    public double toDouble(Object value) {
        return value instanceof Number number
                ? number.doubleValue()
                : Double.parseDouble(String.valueOf(value));
    }

    public int toInt(Object value) {
        return value instanceof Number number
                ? number.intValue()
                : Integer.parseInt(String.valueOf(value));
    }

    public boolean toBoolean(@Nullable Object value, boolean defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    public boolean isBoolean(@Nullable String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }

    /**
     * Вызывает метод, которого может не быть на текущей версии сервера.
     *
     * @return результат вызова или {@code null}, если метод отсутствует либо вызов упал
     */
    public @Nullable Object invokeOptional(Object target, String methodName, Class<?>[] parameterTypes, Object... args) {
        try {
            Method method = target.getClass().getMethod(methodName, parameterTypes);
            return method.invoke(target, args);
        } catch (NoSuchMethodException ignored) {
            return null;
        } catch (ReflectiveOperationException exception) {
            Bukkit.getLogger().warning("Ошибка вызова " + methodName + ": " + exception.getMessage());
            return null;
        }
    }
}
