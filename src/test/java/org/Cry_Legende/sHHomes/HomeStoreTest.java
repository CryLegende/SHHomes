package org.Cry_Legende.sHHomes;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeStoreTest {

    @TempDir
    Path dir;
    private HomeStore store;
    private final UUID player = UUID.randomUUID();

    @BeforeEach
    void open() {
        Logger log = Logger.getAnonymousLogger();
        log.setLevel(Level.OFF);
        store = new HomeStore(log, dir.toFile());
    }

    @AfterEach
    void close() {
        store.shutdown();
    }

    private static Home home(String id) {
        return new Home(new Location(null, 1, 2, 3), "Nom", id, "RED_BED");
    }

    private Path file() {
        return dir.resolve(player + ".json");
    }

    @Test
    void unJoueurQuiRevientAussitotRetrouveSesDerniersChangements() {
        for (int i = 1; i <= 200; i++) {
            store.join(player);
            store.get(player).add(home("home" + i));
            store.save(player);
            store.unload(player);
        }
        assertEquals(200, store.get(player).size());
        assertNotNull(store.find(player, "HOME200"));
    }

    @Test
    void leDernierHomeSupprimeEffaceLeFichier() {
        store.get(player).add(home("a"));
        store.save(player);
        store.get(player).clear();
        store.save(player);
        store.shutdown();
        assertFalse(Files.exists(file()));
    }

    @Test
    void unFichierIllisibleNestJamaisReecrit() throws IOException {
        Files.writeString(file(), "[{\"id\": ");
        assertTrue(store.get(player).isEmpty());
        store.get(player).add(home("a"));
        store.save(player);
        store.shutdown();
        assertEquals("[{\"id\": ", Files.readString(file()));
    }

    @Test
    void unDepartNeRelitPasLeFichierDuJoueur() {
        store.get(player).add(home("a"));
        store.save(player);
        store.unload(player);
        // une sauvegarde qui arrive après le départ ne fait rien
        store.save(player);
        assertEquals(1, store.get(player).size());
    }
}
