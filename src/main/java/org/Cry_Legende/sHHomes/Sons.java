package org.Cry_Legende.sHHomes;

import org.Cry_Legende.socle.NomsJeu;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

/**
 * Sons de la charte SkyHand, réglés dans la section « sons » de la config : son (nom Bukkit ou clé du jeu), volume et pitch, ou
 * le nom seul. Un son vide ou « none » ne joue rien.
 */
final class Sons {

    private Sons() {
    }

    /** Joue au seul joueur le son « sons.<cle> » de la config. */
    static void joue(Player joueur, ConfigurationSection config, String cle, Logger log) {
        String chemin = "sons." + cle;
        boolean nomSeul = config.isString(chemin);
        String nom = config.getString(nomSeul ? chemin : chemin + ".son");
        if (nom == null || nom.isBlank() || nom.strip().equalsIgnoreCase("none")) {
            return;
        }
        Sound son = NomsJeu.son(nom, log, "config.yml, " + chemin);
        if (son != null) {
            joueur.playSound(joueur.getLocation(), son, nomSeul ? 1f : (float) config.getDouble(chemin + ".volume", 1),
                nomSeul ? 1f : (float) config.getDouble(chemin + ".pitch", 1));
        }
    }
}
