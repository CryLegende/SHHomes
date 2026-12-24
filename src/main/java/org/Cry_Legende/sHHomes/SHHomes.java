package org.Cry_Legende.sHHomes;

import com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI;
import com.bgsoftware.superiorskyblock.api.island.Island;
import com.bgsoftware.superiorskyblock.api.world.Dimension;
import com.bgsoftware.superiorskyblock.api.wrappers.SuperiorPlayer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.sHHomes.menu.Menu;
import org.Cry_Legende.socle.DialogBlindness;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.NomsJeu;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class SHHomes extends JavaPlugin implements Listener {

    /** /home <id> forcer : venir à un home dont l'arrivée est refusée. */
    static final String FORCE = "forcer";

    private static final Material[] BEDS = {Material.RED_BED, Material.ORANGE_BED, Material.YELLOW_BED, Material.LIME_BED,
        Material.GREEN_BED, Material.CYAN_BED, Material.LIGHT_BLUE_BED, Material.BLUE_BED, Material.PURPLE_BED,
        Material.MAGENTA_BED, Material.PINK_BED, Material.BROWN_BED, Material.BLACK_BED};

    /**
     * Saisie en attente dans le chat : nouveau nom ou nouvel ID d'un home.
     */
    public enum Edit {NAME, ID}

    private record PendingEdit(Edit type, Home home) {
    }

    /**
     * Issue d'une modification d'ID ou de nom.
     */
    private enum Commit {DONE, ID_TAKEN}

    /**
     * Position d'un home par rapport à l'île du joueur. UNKNOWN : l'île ou son monde n'est pas connu de ce
     * serveur, on ne peut pas juger.
     */
    public enum IslandCheck {INSIDE, OUTSIDE, UNKNOWN}

    private HomeStore store;
    // config.yml et messages.yml tels que lus par le dernier chargement réussi
    private FileConfiguration settings;
    private FileConfiguration messages;
    private final Map<UUID, PendingEdit> pending = new ConcurrentHashMap<>();
    // Joueurs dont le départ vers un home se prépare : une seule demande à la fois
    private final Set<UUID> leaving = ConcurrentHashMap.newKeySet();
    // Home cliqué dans le menu, le temps que s'exécute la commande /home que ce clic fait taper
    private final Map<UUID, Home> picked = new ConcurrentHashMap<>();
    // null sur un serveur sans dialogues (avant 1.21.6) : tout passe alors par le chat
    private Dialogs dialogs;
    // Aveugle le joueur tant qu'un dialogue est affiché ; null sur un serveur sans dialogues
    private DialogBlindness blindness;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        saveDefaultConfig();
        saveMessagesIfAbsent();
        try {
            applyFiles(readFiles());
        } catch (ConfigException e) {
            getLogger().severe("Fichier " + e.getFile() + " illisible, valeurs du jar utilisées : " + e.getMessage());
            settings = bundled("config.yml");
            messages = bundled("messages.yml");
        }
        store = new HomeStore(getLogger(), new File(getDataFolder(), "data"));
        Bukkit.getOnlinePlayers().forEach(p -> store.join(p.getUniqueId()));

        Commands commands = new Commands(this);
        for (String name : List.of("home", "sethome", "delhome")) {
            getCommand(name).setExecutor(commands);
            getCommand(name).setTabCompleter(commands);
        }
        AdminCommand admin = new AdminCommand(this);
        getCommand("shhomes").setExecutor(admin);
        getCommand("shhomes").setTabCompleter(admin);
        getServer().getPluginManager().registerEvents(this, this);
        enableDialogs();
    }

    @Override
    public void onDisable() {
        if (dialogs != null) {
            dialogs.clear();
        }
        if (blindness != null) {
            blindness.shutdown();
        }
        Bukkit.getOnlinePlayers().forEach(p -> {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                p.closeInventory();
            }
        });
        if (store != null) {
            store.shutdown();
        }
    }

    /** Erreur de lecture d'un fichier de configuration : nom du fichier et cause. */
    public static final class ConfigException extends Exception {
        private final String file;

        ConfigException(String file, String message) {
            super(message);
            this.file = file;
        }

        public String getFile() {
            return file;
        }
    }

    /** config.yml (réglages, menus, dialogues, groupes), tel que lu par le dernier chargement réussi. */
    @Override
    public FileConfiguration getConfig() {
        return settings != null ? settings : super.getConfig();
    }

    /**
     * Lit config.yml et messages.yml sans rien remplacer : si l'un des deux est invalide, l'exception porte le fichier
     * en cause et l'ancienne configuration reste en place. Les fichiers lus sont appliqués par {@link #applyFiles}.
     */
    public FileConfiguration[] readFiles() throws ConfigException {
        return new FileConfiguration[]{readYaml("config.yml"), readYaml("messages.yml")};
    }

    public void applyFiles(FileConfiguration[] files) {
        settings = files[0];
        messages = files[1];
        if (blindness != null) {
            blindness.setEnabled(settings.getBoolean("aveugler-pendant-dialogues", true));
        }
    }

    /**
     * Lit un fichier du dossier du plugin, complété des options nouvelles du jar (écrites dans le fichier), avec les
     * valeurs du jar par défaut. Les groupes de config.yml sont ceux du serveur : ceux du jar n'y sont jamais ajoutés.
     */
    private YamlConfiguration readYaml(String name) throws ConfigException {
        try {
            return FichierConfig.charger(this, name, "config.yml".equals(name) ? new String[]{"groups"} : new String[0]);
        } catch (IOException | InvalidConfigurationException e) {
            Throwable cause = e instanceof InvalidConfigurationException && e.getCause() != null ? e.getCause() : e;
            String reason = cause.getMessage() == null ? cause.toString() : cause.getMessage().lines().findFirst().orElse("");
            throw new ConfigException(name, reason);
        }
    }

    private YamlConfiguration bundled(String name) {
        try (InputStream in = getResource(name)) {
            return in == null ? new YamlConfiguration()
                : YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new YamlConfiguration();
        }
    }

    /**
     * Premier démarrage avec ce fichier : messages.yml est créé à partir de la section messages de config.yml
     * (textes déjà en place, sous-section admin comprise), complétée par les textes du jar. La section de config.yml
     * n'est plus lue ensuite.
     */
    private void saveMessagesIfAbsent() {
        File file = new File(getDataFolder(), "messages.yml");
        if (file.exists()) {
            return;
        }
        saveResource("messages.yml", false);
        ConfigurationSection old = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "config.yml"))
            .getConfigurationSection("messages");
        if (old == null) {
            return;
        }
        YamlConfiguration created = YamlConfiguration.loadConfiguration(file);
        for (String path : old.getKeys(true)) {
            if (old.isString(path)) {
                created.set(path, old.getString(path));
            }
        }
        try {
            created.save(file);
            getLogger().info("Messages repris de config.yml dans messages.yml (la section messages de config.yml ne sert plus).");
        } catch (IOException e) {
            getLogger().warning("messages.yml non écrit : " + e.getMessage());
        }
    }

    public HomeStore store() {
        return store;
    }

    // ---- Groupes (permission shhomes.group.<nom>) ----

    public int maxHomes(Player player) {
        ConfigurationSection groups = getConfig().getConfigurationSection("groups");
        int max = getConfig().getInt("groups.default.maxHomes");
        for (String name : groups.getKeys(false)) {
            if (player.hasPermission("shhomes.group." + name.toLowerCase())) {
                max = Math.max(max, groups.getInt(name + ".maxHomes"));
            }
        }
        return max;
    }

    public long cooldown(Player player) {
        ConfigurationSection groups = getConfig().getConfigurationSection("groups");
        long cooldown = getConfig().getLong("groups.default.cooldown");
        for (String name : groups.getKeys(false)) {
            if (player.hasPermission("shhomes.group." + name.toLowerCase())) {
                cooldown = Math.min(cooldown, groups.getLong(name + ".cooldown"));
            }
        }
        return cooldown;
    }

    // ---- Île du joueur ----

    private static Dimension normal() {
        for (Dimension d : Dimension.values()) {
            if (d.getEnvironment() == World.Environment.NORMAL) {
                return d;
            }
        }
        return Dimension.getByName("NORMAL");
    }

    /**
     * Monde normal de l'île, à moins de getIslandSize() du centre.
     */
    public static boolean onOwnIsland(UUID player, String world, double x, double z) {
        return checkIsland(player, world, x, z) == IslandCheck.INSIDE;
    }

    /**
     * Comme {@link #onOwnIsland(UUID, String, double, double)}, en distinguant « hors de l'île » de « île inconnue
     * de ce serveur » (joueur sans île connue, monde des îles absent).
     */
    public static IslandCheck checkIsland(UUID player, String world, double x, double z) {
        SuperiorPlayer sp = SuperiorSkyblockAPI.getPlayer(player);
        Island island = sp == null ? null : sp.getIsland();
        if (island == null) {
            return IslandCheck.UNKNOWN;
        }
        if (world == null) {
            return IslandCheck.OUTSIDE;
        }
        Dimension dimension = normal();
        World islandWorld = SuperiorSkyblockAPI.getIslandsWorld(island, dimension);
        Location center = island.getCenter(dimension);
        if (islandWorld == null || center == null) {
            return IslandCheck.UNKNOWN;
        }
        if (!islandWorld.getName().equalsIgnoreCase(world)) {
            return IslandCheck.OUTSIDE;
        }
        int size = island.getIslandSize();
        boolean inside = x < center.getX() + size && x > center.getX() - size && z < center.getZ() + size && z > center.getZ() - size;
        return inside ? IslandCheck.INSIDE : IslandCheck.OUTSIDE;
    }

    public static boolean onOwnIsland(Player player, Location loc) {
        return loc.getWorld() != null && onOwnIsland(player.getUniqueId(), loc.getWorld().getName(), loc.getX(), loc.getZ());
    }

    // ---- Actions partagées par les commandes et les menus ----

    /**
     * Départ depuis le menu : le joueur tape /home. Ce qui lui refuse la commande (combat, arène, mini-jeu) lui refuse donc
     * aussi le clic, même dans un menu ouvert avant.
     */
    public void teleportFromMenu(Player player, Home home) {
        picked.put(player.getUniqueId(), home);
        // chat() déconnecte un joueur qui envoie un § ou un caractère de contrôle
        player.chat("/home " + home.getId().replaceAll("[\\p{Cntrl}§]", ""));
        if (picked.remove(player.getUniqueId()) != null) {
            // refusée avant d'arriver ici : celui qui l'a refusée a dit pourquoi
            son(player, "refus");
        }
    }

    /** Home du clic qui a fait taper cette commande /home ; null si le joueur l'a tapée lui-même. */
    Home picked(Player player) {
        return picked.remove(player.getUniqueId());
    }

    /**
     * Le joueur va à son home. Les chunks d'arrivée se chargent sans bloquer le serveur, puis l'arrivée est contrôlée (voir
     * {@link Arrival}) : une mauvaise arrivée est refusée avec sa raison et un texte cliquable pour venir quand même.
     *
     * @param force le joueur a demandé à venir quand même : pas de contrôle de l'arrivée
     * @return false si c'est refusé tout de suite (message envoyé), true si le départ se prépare
     */
    public boolean teleport(Player player, Home home, boolean force) {
        Location location = home.getLocation();
        if (location == null) {
            // monde non chargé (SuperiorSkyblock2 absent ou en échec) : on ne peut pas juger, le home est gardé
            send(player, "notValidHome");
            return false;
        }
        IslandCheck check = checkIsland(player.getUniqueId(), home.getWorld(), home.getX(), home.getZ());
        if (check != IslandCheck.INSIDE) {
            store.get(player.getUniqueId()).remove(home);
            store.save(player.getUniqueId());
            getLogger().info("Home " + home.getId() + " de " + player.getName() + " supprimé (hors de son île) : "
                + home.getWorld() + " " + (int) home.getX() + " " + (int) home.getY() + " " + (int) home.getZ());
            send(player, "notValidHome");
            return false;
        }
        long wait = home.getLastUse() + cooldown(player) * 1000L - System.currentTimeMillis();
        if (home.getLastUse() != 0L && wait > 0) {
            send(player, "needToWait", "%time%", String.valueOf(wait / 1000L));
            return false;
        }
        if (!leaving.add(player.getUniqueId())) {
            // un départ se prépare déjà (double clic)
            return true;
        }
        if (force || !getConfig().getBoolean("arrivee.controle")) {
            depart(player, home, location, false);
        } else {
            Arrival.load(location).thenRun(() -> Bukkit.getScheduler().runTask(this, () -> checkArrival(player, home, location)));
        }
        return true;
    }

    private void checkArrival(Player player, Home home, Location location) {
        leaving.remove(player.getUniqueId());
        if (!player.isOnline()) {
            return;
        }
        Arrival arrival = Arrival.at(location, getConfig().getInt("arrivee.sol-max"));
        // un joueur qui a le droit de voler n'a pas besoin de sol : il arrive en vol
        boolean flying = arrival == Arrival.NO_GROUND && player.getAllowFlight();
        if (arrival == Arrival.OK || flying || player.getGameMode() == GameMode.SPECTATOR) {
            depart(player, home, location, flying);
            return;
        }
        son(player, "refus");
        sendWithButton(player, arrival.message, "/home " + home.getId() + " " + FORCE);
    }

    /**
     * Le délai du home ne commence qu'à l'arrivée : une téléportation annulée par un autre plugin (combat), qui en dit la
     * raison, ne le prend pas.
     */
    private void depart(Player player, Home home, Location location, boolean flying) {
        leaving.add(player.getUniqueId());
        // « COMMAND » : une téléportation demandée par le joueur, que le mode combat refuse
        player.teleportAsync(location, PlayerTeleportEvent.TeleportCause.COMMAND).whenComplete((done, error) -> {
            leaving.remove(player.getUniqueId());
            if (!Boolean.TRUE.equals(done) || !player.isOnline()) {
                return;
            }
            if (flying && player.getAllowFlight()) {
                player.setFlying(true);
            }
            home.setLastUse(System.currentTimeMillis());
            store.save(player.getUniqueId());
            son(player, "teleportation");
            send(player, "teleportComplete", "%home%", home.getDisplayName(), "%id%", home.getId());
        });
    }

    /** Téléportation du staff au home d'un joueur, sans contrôle ni délai. */
    public void teleportTo(Player player, Location location) {
        player.teleportAsync(location).thenAccept(ok -> {
            if (ok) {
                son(player, "teleportation");
            }
        });
    }

    /**
     * Crée un home à la position du joueur ; id null = premier "homeN" libre.
     */
    public boolean createHome(Player player, String id) {
        List<Home> homes = store.get(player.getUniqueId());
        if (homes.size() >= maxHomes(player)) {
            send(player, "reachedMaxHomes");
            return false;
        }
        boolean chosen = id != null;
        if (!chosen) {
            int i = homes.size() + 1;
            while (store.find(player.getUniqueId(), "home" + i) != null) {
                i++;
            }
            id = "home" + i;
        } else if (store.find(player.getUniqueId(), id) != null) {
            send(player, "alreadyID");
            return false;
        }
        if (!onOwnIsland(player, player.getLocation())) {
            send(player, "notOnIsland");
            return false;
        }
        String pattern = getConfig().getString("menus.home.items.homes.set.name", "&6Home &e#%id%");
        List<Material> icons = newHomeMaterials();
        String bed = icons.get(ThreadLocalRandom.current().nextInt(icons.size())).name();
        homes.add(new Home(player.getLocation(), pattern.replace("%id%", id), id, bed));
        store.save(player.getUniqueId());
        if (chosen) {
            send(player, "homeCreated", "%id%", id);
        } else {
            send(player, "homeCreated", "%home%", pattern, "%id%", id);
        }
        return true;
    }

    public void startEdit(Player player, Edit type, Home home) {
        if (dialogs != null && dialogs.supported(player)) {
            player.closeInventory();
            if (editDialog(player, type, home, null, null)) {
                return;
            }
        }
        chatEdit(player, type, home);
    }

    /**
     * Saisie dans le chat (clients sans dialogues, ou dialogues désactivés).
     */
    private void chatEdit(Player player, Edit type, Home home) {
        pending.put(player.getUniqueId(), new PendingEdit(type, home));
        send(player, type == Edit.NAME ? "changingName" : "changingID");
        player.closeInventory();
    }

    // ---- Dialogues natifs (clients 1.21.6 et plus) ----

    private void enableDialogs() {
        try {
            Class.forName("io.papermc.paper.event.player.PlayerCustomClickEvent");
            blindness = new DialogBlindness(this, getConfig().getBoolean("aveugler-pendant-dialogues", true));
            dialogs = new Dialogs(this, blindness);
            getServer().getPluginManager().registerEvents(dialogs, this);
        } catch (ClassNotFoundException | LinkageError e) {
            dialogs = null;
            getLogger().info("Dialogues indisponibles sur ce serveur : saisie dans le chat.");
        }
    }

    /**
     * Texte de la section dialogues. Aucune valeur par défaut explicite ici : une clé absente du config.yml du serveur
     * retombe sur celle du config.yml embarqué dans le jar (les défauts que Bukkit attache à getConfig()).
     */
    String dialogText(String path, String... replacements) {
        String text = getConfig().getString("dialogues." + path);
        return replace(text == null ? "" : text, replacements);
    }

    private List<String> dialogLines(String path, String... replacements) {
        List<String> out = new ArrayList<>();
        for (String line : getConfig().getStringList("dialogues." + path)) {
            out.add(replace(line, replacements));
        }
        return out;
    }

    private static String replace(String text, String... replacements) {
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            text = text.replace(replacements[i], replacements[i + 1]);
        }
        return text;
    }

    private int dialogMax(Edit type) {
        return Math.max(1, getConfig().getInt("dialogues." + (type == Edit.NAME ? "nom" : "id") + ".longueur-max", 256));
    }

    /**
     * Dialogue de nom ou d'ID. typed = ce que le joueur avait écrit avant une erreur, error = ligne rouge en tête.
     *
     * @return false si le dialogue n'a pas pu être préparé
     */
    private boolean editDialog(Player player, Edit type, Home home, String typed, String error) {
        String section = type == Edit.NAME ? "nom" : "id";
        String[] vars = {"%home%", home.getDisplayName(), "%id%", home.getId()};
        String initial = typed != null ? typed : type == Edit.NAME ? home.getDisplayName() : home.getId();
        Dialogs.Screen screen = new Dialogs.Screen(dialogText(section + ".titre", vars), dialogLines(section + ".corps", vars), error,
            new Dialogs.Field(dialogText(section + ".champ", vars), initial, dialogMax(type)),
            dialogText("boutons.valider"), dialogText("boutons.annuler"));
        return dialogs.show(player, section, screen, (p, confirmed, text) -> onEdited(p, type, home, confirmed, text),
            () -> chatEdit(player, type, home));
    }

    private void onEdited(Player player, Edit type, Home home, boolean confirmed, String text) {
        if (!confirmed) {
            send(player, "changeCancel");
            return;
        }
        // le home a pu être supprimé pendant que la fenêtre était ouverte
        if (!store.get(player.getUniqueId()).contains(home)) {
            send(player, "unknownHome");
            return;
        }
        String message = text == null ? "" : text.trim();
        int max = dialogMax(type);
        String error = null;
        if (message.isEmpty()) {
            error = "vide";
        } else if (message.length() > max) {
            error = "trop-long";
        } else if (message.chars().anyMatch(c -> c < 32 || c == 127)) {
            error = "caracteres";
        }
        if (error != null) {
            son(player, "refus");
            editDialog(player, type, home, text, dialogText("erreurs." + (type == Edit.NAME ? "nom-" : "id-") + error, "%max%", String.valueOf(max)));
            return;
        }
        if (commit(player, type, home, message) == Commit.ID_TAKEN) {
            son(player, "refus");
            editDialog(player, type, home, text, dialogText("erreurs.id-utilise"));
        }
    }

    /**
     * Demande de confirmation de suppression d'un home, par dialogue si le client le permet.
     *
     * @param gui ouvre le menu de confirmation classique (si l'affichage du dialogue échoue)
     * @return false si le dialogue n'est pas utilisable : l'appelant ouvre alors le menu classique
     */
    public boolean askDelete(Player viewer, Player owner, Home home, boolean admin, Runnable gui) {
        if (dialogs == null || !dialogs.supported(viewer)) {
            return false;
        }
        viewer.closeInventory();
        String[] vars = {"%home%", home.getDisplayName(), "%id%", home.getId(), "%joueur%", owner.getName()};
        Dialogs.Screen screen = new Dialogs.Screen(dialogText("suppression.titre", vars),
            dialogLines(admin ? "suppression.corps-admin" : "suppression.corps", vars), null, null,
            dialogText("suppression.oui"), dialogText("suppression.non"));
        UUID ownerId = owner.getUniqueId();
        return dialogs.show(viewer, "suppression", screen, (p, confirmed, text) -> onDeleteAnswer(p, ownerId, home, admin, confirmed), gui);
    }

    private void onDeleteAnswer(Player viewer, UUID ownerId, Home home, boolean admin, boolean confirmed) {
        Player owner = Bukkit.getPlayer(ownerId);
        if (!confirmed) {
            // même retour que le bouton « Ne pas supprimer le Home » du menu
            son(viewer, "navigation");
            if (admin && owner != null) {
                new Menu.Admin(this, viewer, owner).open();
            } else if (!admin) {
                new Menu.Settings(this, viewer, home).open();
            }
            return;
        }
        if (owner == null) {
            son(viewer, "refus");
            send(viewer, "admin.unknownPlayer");
            return;
        }
        // mêmes droits que pour ouvrir le menu : soi-même, ou le staff
        if (admin ? !viewer.hasPermission("shhomes.admin.delete") : !viewer.getUniqueId().equals(ownerId)) {
            son(viewer, "refus");
            send(viewer, "noPerm");
            return;
        }
        if (store.get(ownerId).remove(home)) {
            son(viewer, "validation");
            store.save(ownerId);
            if (admin) {
                send(viewer, "admin.delete", "%home%", home.getDisplayName(), "%joueur%", owner.getName(), "%id%", home.getId());
            } else {
                send(viewer, "homeDeleted", "%home%", home.getDisplayName(), "%id%", home.getId());
            }
        } else {
            son(viewer, "refus");
            send(viewer, "unknownHome");
        }
    }

    // ---- Messages et sons ----

    @SuppressWarnings("deprecation")
    public static String color(String text) {
        return text == null ? "" : ChatColor.translateAlternateColorCodes('&', text);
    }

    /** Objets parmi lesquels l'icône d'un nouveau home est tirée (settings.newHomeMaterials), les lits par défaut. */
    private List<Material> newHomeMaterials() {
        List<Material> out = new ArrayList<>();
        for (String name : getConfig().getStringList("settings.newHomeMaterials")) {
            Material m = NomsJeu.materiau(name, getLogger(), "config.yml, settings.newHomeMaterials");
            if (m != null && m.isItem() && !m.isAir()) {
                out.add(m);
            }
        }
        return out.isEmpty() ? List.of(BEDS) : out;
    }

    /** Texte de messages.yml (celui du jar s'il manque), sans couleurs ni remplacement ; {@code def} s'il n'existe nulle part. */
    public String text(String path, String def) {
        String t = messages.getString(path);
        return t != null ? t : def;
    }

    public void send(CommandSender target, String path, String... replacements) {
        String message = messages.getString(path);
        if (message == null || message.isEmpty()) {
            return;
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            message = message.replace(replacements[i], replacements[i + 1]);
        }
        target.sendMessage(color(message));
    }

    /** Message dont %venir% devient le bouton arrivalForce, qui lance {@code command}. */
    private void sendWithButton(Player player, String path, String command) {
        String message = messages.getString(path);
        if (message == null || message.isEmpty()) {
            return;
        }
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
        Component button = legacy.deserialize(color(text("arrivalForce", "")))
            .clickEvent(ClickEvent.runCommand(command))
            .hoverEvent(HoverEvent.showText(legacy.deserialize(color(text("arrivalForceHover", "")))));
        player.sendMessage(legacy.deserialize(color(message)).replaceText(b -> b.matchLiteral("%venir%").replacement(button)));
    }

    /**
     * Joue au joueur un son de la charte (section « sons » de config.yml).
     */
    public void son(Player player, String cle) {
        Sons.joue(player, getConfig(), cle);
    }

    // ---- Événements ----

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        store.join(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
        leaving.remove(event.getPlayer().getUniqueId());
        store.unload(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingEdit edit = pending.remove(player.getUniqueId());
        if (edit == null) {
            return;
        }
        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(this, () -> applyEdit(player, edit, message));
    }

    private void applyEdit(Player player, PendingEdit edit, String message) {
        // parti entre le message et ce tick : store().get() rechargerait ses homes sans jamais les décharger
        if (!player.isOnline()) {
            return;
        }
        Home home = edit.home();
        if (message.equalsIgnoreCase(getConfig().getString("settings.cancelWord", "annuler"))) {
            send(player, "changeCancel");
            return;
        }
        if (!store.get(player.getUniqueId()).contains(home)) {
            return;
        }
        if (commit(player, edit.type(), home, message) == Commit.ID_TAKEN) {
            son(player, "refus");
            send(player, "alreadyID");
        }
    }

    /**
     * Applique le nouveau nom ou le nouvel ID (chemin par le chat et chemin par le dialogue).
     */
    private Commit commit(Player player, Edit type, Home home, String message) {
        if (type == Edit.ID) {
            String id = message.split(" ")[0];
            Home other = store.find(player.getUniqueId(), id);
            if (id.isEmpty() || (other != null && other != home)) {
                return Commit.ID_TAKEN;
            }
            home.setId(id);
            son(player, "validation");
            send(player, "IDChanged", "%home%", home.getDisplayName());
        } else {
            home.setDisplayName(message);
            son(player, "validation");
            send(player, "nameChanged", "%home%", message, "%id%", home.getId());
        }
        store.save(player.getUniqueId());
        return Commit.DONE;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu menu) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory() && event.getWhoClicked() instanceof Player) {
                menu.click(event);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) {
            event.setCancelled(true);
        }
    }

    public void openHomes(Player player) {
        new Menu.Homes(this, player).open();
    }
}
