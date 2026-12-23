package org.Cry_Legende.sHHomes;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

import java.util.concurrent.CompletableFuture;

/**
 * Ce qui attend un joueur à la position d'un home : la place de son corps, et un sol pas trop loin sous ses pieds.
 */
enum Arrival {

    OK(null),
    /** Un bloc plein, ou presque, prend la place du joueur. */
    BLOCKED("arrivalBlocked"),
    /** Le joueur arriverait dans la lave, ou y tomberait. */
    LAVA("arrivalLava"),
    /** Aucun sol assez près : plateforme cassée, home posé en volant. */
    NO_GROUND("arrivalNoGround");

    /**
     * Volume de collision (1 = un bloc entier) à partir duquel un bloc ne laisse pas la place d'un corps : un bloc entier, un
     * coffre, de la terre labourée, un escalier. Une dalle, un tapis, une porte, une barrière ou une échelle laissent passer.
     */
    private static final double SOLID_VOLUME = 0.6;
    /** Demi-largeur du corps d'un joueur. */
    private static final double HALF_WIDTH = 0.3;

    /** Message de messages.yml qui dit pourquoi l'arrivée est refusée. */
    final String message;

    Arrival(String message) {
        this.message = message;
    }

    /** Charge les chunks sous le joueur à son arrivée, sans bloquer le serveur. */
    static CompletableFuture<Void> load(Location at) {
        CompletableFuture<Void> loaded = new CompletableFuture<>();
        at.getWorld().getChunksAtAsync(chunk(at.getX() - HALF_WIDTH), chunk(at.getZ() - HALF_WIDTH),
            chunk(at.getX() + HALF_WIDTH), chunk(at.getZ() + HALF_WIDTH), true, () -> loaded.complete(null));
        return loaded;
    }

    /**
     * Contrôle d'une position dont les chunks sont chargés (voir {@link #load}).
     *
     * @param depth hauteur de chute acceptée, en blocs, jusqu'à un sol, de l'eau ou une échelle
     */
    static Arrival at(Location at, int depth) {
        World world = at.getWorld();
        double x = at.getX(), y = at.getY(), z = at.getZ();
        // un peu plus fin que le joueur, pour ne pas compter le mur qu'il touche ; à partir d'un demi-bloc au-dessus des pieds, qui
        // peuvent être dans une dalle ou un lit posés après coup
        BoundingBox body = new BoundingBox(x - 0.25, y + 0.5, z - 0.25, x + 0.25, y + 1.75, z + 0.25);
        boolean lava = false;
        for (int by = floor(y); by <= floor(body.getMaxY()); by++) {
            for (int bx = floor(body.getMinX()); bx <= floor(body.getMaxX()); bx++) {
                for (int bz = floor(body.getMinZ()); bz <= floor(body.getMaxZ()); bz++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (fills(block, body)) return BLOCKED;
                    lava |= block.getType() == Material.LAVA;
                }
            }
        }
        if (lava) return LAVA;
        for (int by = floor(y); by >= floor(y) - depth; by--) {
            for (int bx = floor(x - HALF_WIDTH); bx <= floor(x + HALF_WIDTH); bx++) {
                for (int bz = floor(z - HALF_WIDTH); bz <= floor(z + HALF_WIDTH); bz++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (holds(block, x, z)) return OK;
                    lava |= block.getType() == Material.LAVA;
                }
            }
            if (lava) return LAVA;
        }
        return NO_GROUND;
    }

    private static boolean fills(Block block, BoundingBox body) {
        double volume = 0;
        boolean touches = false;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            volume += box.getVolume();
            touches |= box.shift(block.getX(), block.getY(), block.getZ()).overlaps(body);
        }
        return touches && volume >= SOLID_VOLUME;
    }

    /** Ce bloc arrête la chute d'un joueur qui tombe dessus en (x, z). */
    private static boolean holds(Block block, double x, double z) {
        Material type = block.getType();
        if (type.isAir()) return false;
        if (type == Material.COBWEB || type == Material.POWDER_SNOW || Tag.CLIMBABLE.isTagged(type)
            || Tag.FLUIDS_WATER.isTagged(block.getWorld().getFluidData(block.getX(), block.getY(), block.getZ()).getFluidType())) return true;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            // une trappe ouverte ou une porte, contre le bord, ne porte pas
            if (block.getX() + box.getMinX() < x + HALF_WIDTH && block.getX() + box.getMaxX() > x - HALF_WIDTH
                && block.getZ() + box.getMinZ() < z + HALF_WIDTH && block.getZ() + box.getMaxZ() > z - HALF_WIDTH) return true;
        }
        return false;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static int chunk(double value) {
        return floor(value) >> 4;
    }
}
