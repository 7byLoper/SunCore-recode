package ru.loper.suncore.api.colorize;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

@UtilityClass
public class ComponentColorize {
    private final Pattern HEX_PATTERN = Pattern.compile("([&§]#[A-Fa-f0-9]{6})|([&§][xX]([&§][A-Fa-f0-9]){6})");
    private final Pattern INCOMPLETE_HEX_PATTERN = Pattern.compile("[&§][xX](?:[&§][A-Fa-f0-9]){0,5}[&§]?");
    private final Pattern HEX_PREFIX_CHARS = Pattern.compile("[&§#xX]");
    private final String COLOR_CODES = "0123456789AaBbCcDdEeFfKkLlMmNnOoRrXx";
    private final int MAX_CACHED_TEXT_LENGTH = 2048;
    private final Cache<String, Component> MINI_MESSAGE_CACHE = CacheBuilder.newBuilder()
            .maximumWeight(262_144)
            .weigher((String text, Component component) -> Math.max(1, text.length()))
            .expireAfterAccess(5, TimeUnit.MINUTES)
            .build();

    public Component fromLegacyString(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        String legacyString = StringColorize.parse(text);
        return LegacyComponentSerializer.legacyAmpersand().deserialize(legacyString);
    }

    public Component fromMiniMessages(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        if (text.length() > MAX_CACHED_TEXT_LENGTH) {
            return parseMiniMessage(text);
        }

        final Component cached = MINI_MESSAGE_CACHE.getIfPresent(text);
        if (cached != null) {
            return cached;
        }

        final Component parsed = parseMiniMessage(text);
        MINI_MESSAGE_CACHE.put(text, parsed);
        return parsed;
    }

    private Component parseMiniMessage(String text) {
        Matcher matcher = HEX_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder(text.length());

        while (matcher.find()) {
            String hex = HEX_PREFIX_CHARS.matcher(matcher.group(0)).replaceAll("");
            matcher.appendReplacement(sb, "<reset><#" + hex + ">");
        }

        text = matcher.appendTail(sb).toString();
        text = INCOMPLETE_HEX_PATTERN.matcher(text).replaceAll("");

        text = translateAlternateColorCodes('&', text)
                .replace("§0", "<!b><!i><!u><!st><!obf><black>")
                .replace("§1", "<!b><!i><!u><!st><!obf><dark_blue>")
                .replace("§2", "<!b><!i><!u><!st><!obf><dark_green>")
                .replace("§3", "<!b><!i><!u><!st><!obf><dark_aqua>")
                .replace("§4", "<!b><!i><!u><!st><!obf><dark_red>")
                .replace("§5", "<!b><!i><!u><!st><!obf><dark_purple>")
                .replace("§6", "<!b><!i><!u><!st><!obf><gold>")
                .replace("§7", "<!b><!i><!u><!st><!obf><gray>")
                .replace("§8", "<!b><!i><!u><!st><!obf><dark_gray>")
                .replace("§9", "<!b><!i><!u><!st><!obf><blue>")
                .replace("§a", "<!b><!i><!u><!st><!obf><green>")
                .replace("§b", "<!b><!i><!u><!st><!obf><aqua>")
                .replace("§c", "<!b><!i><!u><!st><!obf><red>")
                .replace("§d", "<!b><!i><!u><!st><!obf><light_purple>")
                .replace("§e", "<!b><!i><!u><!st><!obf><yellow>")
                .replace("§f", "<!b><!i><!u><!st><!obf><white>")
                .replace("§r", "<reset>")
                .replace("§k", "<obfuscated>")
                .replace("§l", "<bold>")
                .replace("§m", "<strikethrough>")
                .replace("§n", "<underlined>")
                .replace("§o", "<italic>")
                .replace("§", "");

        return MiniMessage.miniMessage().deserialize(text).compact();
    }

    public String convertMiniMessage(Component component) {
        if (component == null) {
            return "";
        }

        return MiniMessage.miniMessage().serialize(component);
    }

    @Contract("_, _ -> new")
    private @NotNull String translateAlternateColorCodes(char altColorChar, @NotNull String textToTranslate) {
        char[] b = textToTranslate.toCharArray();

        for (int i = 0; i < b.length - 1; ++i) {
            if ((b[i] == altColorChar || b[i] == '§') && COLOR_CODES.indexOf(b[i + 1]) > -1) {
                b[i] = 167;
                b[i + 1] = Character.toLowerCase(b[i + 1]);
            }
        }

        return new String(b);
    }

    public String convertLegacyString(Component component) {
        if (component == null) {
            return "";
        }

        return LegacyComponentSerializer.legacySection().serialize(component);
    }
}
