package com.jandroguard.core.resources;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Loads AOSP permissions and API permission mappings from bundled JSON resources.
 * Converted from androguard/core/api_specific_resources/__init__.py.
 */
public final class PermissionLoader {
    private static final Logger logger = LoggerFactory.getLogger(PermissionLoader.class);
    private static final Gson GSON = new Gson();

    private PermissionLoader() {}

    /**
     * Load permissions for the given API level.
     * Has fallback logic to select the closest available API level.
     *
     * @param apiLevel the API level
     * @return map of permission name to permission info
     */
    public static Map<String, Map<String, String>> loadPermissions(int apiLevel) {
        return loadPermissions(apiLevel, "permissions");
    }

    /**
     * Load permissions or permission groups for the given API level.
     *
     * @param apiLevel the API level
     * @param permType "permissions" or "groups"
     * @return the permissions map
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Map<String, String>> loadPermissions(int apiLevel, String permType) {
        if (!permType.equals("permissions") && !permType.equals("groups")) {
            throw new IllegalArgumentException("Unknown permission type: " + permType);
        }

        List<Integer> levels = getAvailableLevels("aosp_permissions");
        if (levels.isEmpty()) {
            logger.error("No permissions available, cannot load!");
            return Collections.emptyMap();
        }

        // Clamp to available range
        if (apiLevel > Collections.max(levels)) {
            int maxLevel = Collections.max(levels);
            logger.warn("Requested API level {} is larger than maximum available, using {} instead.",
                    apiLevel, maxLevel);
            apiLevel = maxLevel;
        } else if (apiLevel < Collections.min(levels)) {
            int minLevel = Collections.min(levels);
            logger.warn("Requested API level {} is smaller than minimum available, using {} instead.",
                    apiLevel, minLevel);
            apiLevel = minLevel;
        } else if (!levels.contains(apiLevel)) {
            // Find the closest lower level
            int finalApiLevel = apiLevel;
            int lowerLevel = levels.stream()
                    .filter(l -> l < finalApiLevel)
                    .max(Integer::compareTo)
                    .orElse(Collections.min(levels));
            logger.warn("Requested API level {} not found, using {} instead.", apiLevel, lowerLevel);
            apiLevel = lowerLevel;
        }

        String resourcePath = "/aosp_permissions/permissions_" + apiLevel + ".json";
        try (InputStream is = PermissionLoader.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                return Collections.emptyMap();
            }
            Type type = new TypeToken<Map<String, Map<String, Map<String, String>>>>(){}.getType();
            Map<String, Map<String, Map<String, String>>> data =
                    GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), type);
            Map<String, Map<String, String>> result = data.get(permType);
            return result != null ? result : Collections.emptyMap();
        } catch (Exception e) {
            logger.error("Failed to load permissions for API level {}", apiLevel, e);
            return Collections.emptyMap();
        }
    }

    /**
     * Load the API/Permission mappings for the given API level.
     *
     * @param apiLevel the API level
     * @return map of method signature to list of permissions
     */
    public static Map<String, List<String>> loadPermissionMappings(int apiLevel) {
        String resourcePath = "/api_permission_mappings/permissions_" + apiLevel + ".json";
        try (InputStream is = PermissionLoader.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                return Collections.emptyMap();
            }
            Type type = new TypeToken<Map<String, List<String>>>(){}.getType();
            return GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), type);
        } catch (Exception e) {
            logger.error("Failed to load permission mappings for API level {}", apiLevel, e);
            return Collections.emptyMap();
        }
    }

    /**
     * Scan for available API levels in the bundled resources.
     */
    private static List<Integer> getAvailableLevels(String subDir) {
        // Since we bundle known levels, enumerate them
        List<Integer> levels = new ArrayList<>();
        for (int i = 1; i <= 36; i++) {
            String path = "/" + subDir + "/permissions_" + i + ".json";
            if (PermissionLoader.class.getResource(path) != null) {
                levels.add(i);
            }
        }
        return levels;
    }
}
