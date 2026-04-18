package com.voidbound.api;

import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Optional;

/**
 * Thin wrapper around Bukkit's ServicesManager for cross-plugin service lookups.
 *
 * Usage:
 *   Optional<XPProvider> xp = ServiceLocator.get(XPProvider.class);
 *   xp.ifPresent(p -> p.deductXP(profileId, cost, "TRPUR", "trait purchase"));
 *
 * Returns empty Optional if the service is not yet registered (plugin not loaded or still loading).
 * Callers should handle the empty case as graceful degradation — show an error to the player
 * but do not throw.
 */
public final class ServiceLocator {

    private ServiceLocator() {}

    /**
     * Looks up a registered Bukkit service.
     *
     * @param serviceClass the provider interface class (e.g. XPProvider.class)
     * @param <T>          the provider type
     * @return Optional containing the provider, or empty if not registered
     */
    public static <T> Optional<T> get(Class<T> serviceClass) {
        RegisteredServiceProvider<T> rsp = Bukkit.getServicesManager().getRegistration(serviceClass);
        if (rsp == null) {
            return Optional.empty();
        }
        return Optional.of(rsp.getProvider());
    }
}
