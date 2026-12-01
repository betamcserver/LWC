package com.griefcraft.listeners;

import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCPlugin;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.sql.PhysDB.RenameResult;
import com.legacyminecraft.poseidon.event.profile.PlayerProfileNameChangedEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.logging.Logger;

/**
 * Transfers protections, access rights and menu styles to a player's new name
 * when it changes. The protection cache is rebuilt once on the next tick.
 */
public class ProfileMigrationListener implements Listener {

    private static final Logger logger = Logger.getLogger("LWC");

    private final LWCPlugin plugin;

    private boolean flushScheduled;
    private int renamed;
    private int skipped;
    private int failed;

    public ProfileMigrationListener(LWCPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onProfileNameChanged(PlayerProfileNameChangedEvent event) {
        String oldName = event.getOldName();
        String newName = event.getNewName();
        if (newName == null || oldName.equals(newName)) return;

        LWC lwc = plugin.getLWC();
        PhysDB database = lwc.getPhysicalDatabase();
        if (database == null || database.getConnection() == null) {
            logger.severe("LWC: Not migrating protections of " + oldName + " to " + newName + ": the database is not loaded");
            return;
        }

        // Write pending protection updates first, so they don't overwrite the rename
        if (lwc.getUpdateThread() != null) {
            lwc.getUpdateThread().flush();
        }

        RenameResult result = database.renamePlayer(oldName, newName);
        switch (result) {
            case RENAMED:
                renamed++;
                break;
            case TARGET_EXISTS:
                logger.warning("LWC: Not migrating protections of " + oldName + " to " + newName
                        + ": protections or a menu style already exist for the new name");
                skipped++;
                break;
            case FAILED:
                logger.severe("LWC: Failed to migrate protections of " + oldName + " to " + newName);
                failed++;
                break;
            default:
                return;
        }
        scheduleFlush();
    }

    private void scheduleFlush() {
        if (flushScheduled) return;
        flushScheduled = true;
        plugin.getServer().getScheduler().scheduleSyncDelayedTask(plugin, this::flush, 1L);
    }

    private void flush() {
        flushScheduled = false;
        if (renamed > 0) {
            // Cached protections still have the old owner
            plugin.getLWC().getPhysicalDatabase().precache();
        }
        logger.info("LWC: Profile migration: " + renamed + " players renamed, " + skipped + " skipped, " + failed + " failed");
        renamed = 0;
        skipped = 0;
        failed = 0;
    }
}
