package ru.loper.suncore.api.hook.holograms;

import java.util.List;
import org.bukkit.Location;

public interface HologramHook {
    void setup();

    void createHologram(String name, Location location, List<String> lines);

    void updateHologram(String name, Location location, List<String> lines);

    void removeHologram(String name);
}
