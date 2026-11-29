package org.Cry_Legende.sHHomes;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Sons de la charte SkyHand. Chaque son se règle dans la section « sons » de la config : son (nom Bukkit ou clé du jeu),
 * volume et pitch. Un son vide ou « none » ne joue rien. La config est relue à chaque son : un rechargement suffit.
 */
final class Sons {

    private static final Map<String, Sound> CONNUS = new ConcurrentHashMap<>();
    private static final Set<String> SIGNALES = ConcurrentHashMap.newKeySet();

    private Sons() {
    }

    /** Joue au seul joueur le son « sons.<cle> » de la config. */
    static void joue(Player joueur, ConfigurationSection config, String cle) {
        if (joueur == null || !joueur.isOnline() || config == null) {
            return;
        }
        String chemin = "sons." + cle;
        String nom;
        float volume = 1f;
        float pitch = 1f;
        if (config.isString(chemin)) {
            // ancien format : le nom du son seul
            nom = config.getString(chemin);
        } else {
            nom = config.getString(chemin + ".son");
            if (config.contains(chemin + ".volume")) {
                volume = (float) config.getDouble(chemin + ".volume");
            }
            if (config.contains(chemin + ".pitch")) {
                pitch = (float) config.getDouble(chemin + ".pitch");
            }
        }
        if (nom == null || nom.isBlank() || nom.trim().equalsIgnoreCase("none")) {
            return;
        }
        Sound son = trouve(nom.trim());
        if (son == null) {
            if (SIGNALES.add(nom)) {
                Bukkit.getLogger().warning("[SHHomes] Son inconnu dans la config (" + chemin + ") : " + nom);
            }
            return;
        }
        joueur.playSound(joueur.getLocation(), son, volume, pitch);
    }

    /** Nom Bukkit (ENTITY_PLAYER_LEVELUP) ou clé du jeu (minecraft:entity.player.levelup). */
    static Sound trouve(String brut) {
        Sound connu = CONNUS.get(brut);
        if (connu != null) {
            return connu;
        }
        Sound son = null;
        if (brut.indexOf(':') >= 0 || brut.indexOf('.') >= 0) {
            NamespacedKey cle = NamespacedKey.fromString(brut.toLowerCase(Locale.ROOT));
            son = cle == null ? null : Registry.SOUND_EVENT.get(cle);
        } else {
            try {
                son = (Sound) Sound.class.getField(brut.toUpperCase(Locale.ROOT)).get(null);
            } catch (ReflectiveOperationException | ClassCastException e) {
                son = null;
            }
        }
        if (son != null) {
            CONNUS.put(brut, son);
        }
        return son;
    }
}
