package org.Cry_Legende.sHHomes;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Homes des joueurs : un fichier JSON par joueur (data/&lt;uuid&gt;.json), écrit à chaque modification. Lectures et écritures
 * passent par un seul fil, dans l'ordre : un joueur qui revient aussitôt relit bien ce qu'il vient de laisser.
 */
public final class HomeStore {

    private final Logger log;
    private final File dir;
    private final Gson gson = new Gson();
    private final Map<UUID, CompletableFuture<List<Home>>> homes = new ConcurrentHashMap<>();
    // Fichiers illisibles : jamais réécrits pour ne pas effacer les homes du joueur
    private final Set<UUID> broken = ConcurrentHashMap.newKeySet();
    private final ExecutorService disk = Executors.newSingleThreadExecutor(r -> new Thread(r, "SHHomes-fichiers"));

    public HomeStore(Logger log, File dir) {
        this.log = log;
        this.dir = dir;
        dir.mkdirs();
    }

    /** Arrivée d'un joueur : son fichier se lit sans attendre. */
    public void join(UUID player) {
        homes.computeIfAbsent(player, this::load);
    }

    /** Homes du joueur ; attend la fin de la lecture s'il vient d'arriver. */
    public List<Home> get(UUID player) {
        return homes.computeIfAbsent(player, this::load).join();
    }

    public Home find(UUID player, String id) {
        for (Home home : get(player)) {
            if (home.getId().equalsIgnoreCase(id)) {
                return home;
            }
        }
        return null;
    }

    /** À appeler après chaque modification : rien d'autre n'écrit le fichier du joueur. */
    public void save(UUID player) {
        CompletableFuture<List<Home>> loaded = homes.get(player);
        if (loaded == null || broken.contains(player)) {
            return;
        }
        List<Home> list = loaded.join();
        String json = list.isEmpty() ? null : gson.toJson(list);
        disk.execute(() -> write(player, json));
    }

    public void unload(UUID player) {
        homes.remove(player);
    }

    /** Arrêt : les écritures en attente se terminent. */
    public void shutdown() {
        disk.shutdown();
        try {
            if (!disk.awaitTermination(10, TimeUnit.SECONDS)) {
                log.severe("Des homes n'ont pas pu être écrits avant l'arrêt (disque trop lent).");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Homes d'un fichier local.
     *
     * @return null si le fichier est illisible
     */
    public List<Home> readFile(File file) {
        try {
            Home[] array = gson.fromJson(Files.readString(file.toPath(), StandardCharsets.UTF_8), Home[].class);
            return array == null ? new CopyOnWriteArrayList<>() : new CopyOnWriteArrayList<>(array);
        } catch (IOException | JsonParseException e) {
            log.log(Level.SEVERE, "Fichier de homes illisible, laissé intact : " + file.getName(), e);
            return null;
        }
    }

    public File directory() {
        return dir;
    }

    private CompletableFuture<List<Home>> load(UUID player) {
        return CompletableFuture.supplyAsync(() -> read(player), disk);
    }

    private List<Home> read(UUID player) {
        // fichier réparé à la main depuis le dernier échec : on le juge de nouveau, sinon plus rien ne serait sauvé
        broken.remove(player);
        File file = file(player);
        List<Home> list = file.exists() ? readFile(file) : new CopyOnWriteArrayList<>();
        if (list == null) {
            broken.add(player);
            return new CopyOnWriteArrayList<>();
        }
        return list;
    }

    private void write(UUID player, String json) {
        File file = file(player);
        try {
            if (json == null) {
                Files.deleteIfExists(file.toPath());
                return;
            }
            File tmp = new File(dir, file.getName() + ".tmp");
            Files.writeString(tmp.toPath(), json, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.log(Level.SEVERE, "Impossible d'écrire " + file.getName(), e);
        }
    }

    private File file(UUID player) {
        return new File(dir, player + ".json");
    }
}
