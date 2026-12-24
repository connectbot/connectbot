/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2025-2026 Kenny Root
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.connectbot.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.connectbot.data.dao.AutomationActionDao
import org.connectbot.data.dao.ColorSchemeDao
import org.connectbot.data.dao.HostDao
import org.connectbot.data.dao.KnownHostDao
import org.connectbot.data.dao.PortForwardDao
import org.connectbot.data.dao.ProfileDao
import org.connectbot.data.dao.PubkeyDao
import org.connectbot.data.dao.SnippetDao
import org.connectbot.data.entity.AutomationAction
import org.connectbot.data.entity.ColorPalette
import org.connectbot.data.entity.ColorScheme
import org.connectbot.data.entity.Host
import org.connectbot.data.entity.KnownHost
import org.connectbot.data.entity.PortForward
import org.connectbot.data.entity.Profile
import org.connectbot.data.entity.Pubkey
import org.connectbot.data.entity.Snippet
import org.connectbot.data.keyboard.KeyboardDao
import org.connectbot.data.keyboard.KeyboardDefaults
import org.connectbot.data.keyboard.KeyboardItem
import org.connectbot.data.keyboard.KeyboardLayout
import org.connectbot.data.keyboard.KeyboardMacro
import org.connectbot.data.keyboard.KeyboardSettings
import org.connectbot.data.migration.UuidMigration
import java.util.UUID

/**
 * ConnectBot Room database.
 *
 * This database contains all the tables needed to run ConnectBot:
 * - hosts: SSH/Telnet connection configurations
 * - pubkeys: SSH key pairs with security-conscious backup controls
 * - port_forwards: SSH port forwarding rules
 * - known_hosts: SSH host key verification data
 * - color_schemes: Terminal color scheme metadata
 * - color_palette: Terminal color overrides
 * - profiles: Terminal profile configurations
 *
 * Migration Strategy:
 * - Version 1: Initial Room schema (migrated from HostDatabase v27 + PubkeyDatabase v2)
 * - Version 2: Added jump_host_id column for ProxyJump support (AutoMigration)
 * - Version 3: Added unique index on known_hosts (hostname, port) (AutoMigration)
 * - Version 4: Changed known_hosts index to (host_id, host_key) (AutoMigration)
 * - Version 5: Added profiles table and profile_id column to hosts (manual migration)
 * - Version 6: Added force_size_rows and force_size_columns to profiles (AutoMigration)
 * - Version 7: Added ip_version column to hosts for IP version preference (AutoMigration)
 * - Version 8: Added source_addr to port forwards, defaulting to localhost (AutoMigration)
 * - Version 9: Added inline_images to profiles, defaulting to Ask (AutoMigration)
 * - Version 10: Added mosh_port, mosh_server, and locale columns to hosts for Mosh support (AutoMigration)
 * - Version 11: UUID automation actions and port-forward startup preference (manual migration)
 * - Version 12: Added optional Mosh network timeout to hosts (AutoMigration)
 * - Version 13: Added bold_as_bright to profiles, defaulting to enabled (AutoMigration)
 * - Version 14: Added per-host Telnet compatibility preferences (AutoMigration)
 * - Version 15: UUID repository identities and legacy identity mappings (manual migration)
 * - Version 16: Added per-host cryptographic policies (AutoMigration)
 * - Version 17: UUID keyboard layouts, buttons, macros, and host/profile layout selection (AutoMigration)
 *   Includes fit-to-width sizing, preset template keys, five keyboard layers, shared automation macros,
 *   and per-button colors, background opacity, outlines, hold repeat, haptic feedback, and a fixed trailing-edge pinned region.
 * - Version 18: Added base font weight to profiles, defaulting to normal (AutoMigration)
 * - Version 19: Added FIDO2 credential fields to pubkeys (AutoMigration)
 * - Version 20: Added PIV slot to pubkeys, accepting both shipped version-19 layouts (manual migration)
 * - Version 21: Store automatic Mosh locale selection as an empty string (AutoMigration)
 * - Version 22: Distinguish an explicit Default cryptographic policy from inheritance (AutoMigration)
 * - Version 23: Added snippets table for reusable command snippets (manual migration)
 * - Future versions: Use Room AutoMigration when possible for simple schema changes
 *
 * Security Considerations:
 * - Pubkeys table supports per-key backup control via allowBackup field
 * - Custom BackupAgent filters pubkeys during backup/restore operations
 */
@Database(
    entities = [
        Host::class,
        Pubkey::class,
        PortForward::class,
        KnownHost::class,
        ColorScheme::class,
        ColorPalette::class,
        Profile::class,
        AutomationAction::class,
        KeyboardLayout::class,
        KeyboardItem::class,
        KeyboardMacro::class,
        KeyboardSettings::class,
        Snippet::class,
    ],
    version = 23,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 4),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17, spec = ConnectBotDatabase.KeyboardMigration::class),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 20, to = 21, spec = ConnectBotDatabase.LocaleMigration::class),
        AutoMigration(from = 21, to = 22),
    ],
)
@TypeConverters(Converters::class)
abstract class ConnectBotDatabase : RoomDatabase() {
    class LocaleMigration : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            // Normalize the automatic locale setting to an empty string.
            db.execSQL("UPDATE hosts SET locale = '' WHERE locale = 'en_US.UTF-8'")
        }
    }

    abstract fun automationActionDao(): AutomationActionDao
    class KeyboardMigration : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            KeyboardDefaults.seed(db)
        }
    }
    abstract fun keyboardDao(): KeyboardDao
    abstract fun hostDao(): HostDao
    abstract fun pubkeyDao(): PubkeyDao
    abstract fun portForwardDao(): PortForwardDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun colorSchemeDao(): ColorSchemeDao
    abstract fun profileDao(): ProfileDao
    abstract fun snippetDao(): SnippetDao

    companion object {
        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `snippets` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `command` TEXT NOT NULL,
                        `host_pattern` TEXT NOT NULL,
                        `auto_execute` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        // Version 19 shipped both with and without piv_slot. Inspect the table rather than
        // trusting its version or identity hash so either layout upgrades without losing keys.
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val hasPivSlot = db.query("PRAGMA table_info(`pubkeys`)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameIndex) == "piv_slot") found = true
                    }
                    found
                }
                if (!hasPivSlot) {
                    db.execSQL("ALTER TABLE pubkeys ADD COLUMN piv_slot INTEGER")
                }
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE port_forwards ADD COLUMN start_enabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS automation_actions (
                        id TEXT NOT NULL PRIMARY KEY, host_id INTEGER NOT NULL,
                        position INTEGER NOT NULL, type TEXT NOT NULL, text TEXT NOT NULL,
                        regex INTEGER NOT NULL, duration_ms INTEGER NOT NULL,
                        `key` INTEGER NOT NULL, modifiers INTEGER NOT NULL, forward_id INTEGER,
                        failure_policy TEXT NOT NULL,
                        FOREIGN KEY(host_id) REFERENCES hosts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_automation_actions_host_id ON automation_actions(host_id)")
                migratePostLogin(db)
            }
        }

        /** Also used after importing an older JSON backup. Never trims or interprets text. */
        fun migratePostLogin(db: SupportSQLiteDatabase) {
            db.query("SELECT id, post_login FROM hosts WHERE post_login IS NOT NULL AND post_login <> ''").use { cursor ->
                while (cursor.moveToNext()) {
                    db.execSQL(
                        "INSERT INTO automation_actions (id, host_id, position, type, text, regex, duration_ms, `key`, modifiers, forward_id, failure_policy) " +
                            "VALUES (?, ?, 0, 'SEND_TEXT', ?, 0, 30000, 1, 0, NULL, 'STOP')",
                        arrayOf<Any>(UUID.randomUUID().toString(), cursor.getString(0), cursor.getString(1)),
                    )
                }
            }
            db.execSQL("UPDATE hosts SET post_login = NULL WHERE post_login IS NOT NULL")
        }

        val MIGRATION_14_15 = UuidMigration

        /**
         * Migration from version 4 to 5: Add profiles table and profile_id to hosts.
         * Also creates profiles from existing host settings and migrates hosts to use them.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create profiles table
                // Note: No foreign key to color_schemes because built-in color schemes use negative IDs
                // and are virtual (not stored in the database). Only custom schemes have positive IDs.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `icon_color` TEXT,
                        `color_scheme_id` INTEGER NOT NULL DEFAULT -1,
                        `font_family` TEXT,
                        `font_size` INTEGER NOT NULL DEFAULT 10,
                        `del_key` TEXT NOT NULL DEFAULT 'del',
                        `encoding` TEXT NOT NULL DEFAULT 'UTF-8',
                        `emulation` TEXT NOT NULL DEFAULT 'xterm-256color'
                    )
                    """.trimIndent(),
                )

                // Create index on profile name
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_name` ON `profiles` (`name`)")

                // Insert default profile with color_scheme_id = -1 (Default built-in scheme)
                db.execSQL(
                    """
                    INSERT INTO `profiles` (`id`, `name`, `color_scheme_id`, `font_family`, `font_size`, `del_key`, `encoding`, `emulation`)
                    VALUES (1, 'Default', -1, NULL, 10, 'del', 'UTF-8', 'xterm-256color')
                    """.trimIndent(),
                )

                // Create profiles from unique host settings combinations
                // Use a data class key: (color_scheme_id, font_size, del_key, encoding)
                // This groups hosts with identical terminal settings into shared profiles
                db.execSQL(
                    """
                    CREATE TEMP TABLE temp_profile_settings AS
                    SELECT DISTINCT color_scheme_id, font_size, del_key, encoding
                    FROM hosts
                    WHERE NOT (color_scheme_id = 1 AND font_size = 10 AND del_key = 'DEL' AND encoding = 'UTF-8')
                    """.trimIndent(),
                )

                db.execSQL(
                    """
                    INSERT INTO `profiles` (`name`, `color_scheme_id`, `font_size`, `del_key`, `encoding`)
                    SELECT
                        'Migrated Profile ' || ROWID,
                        color_scheme_id,
                        font_size,
                        del_key,
                        encoding
                    FROM temp_profile_settings
                    """.trimIndent(),
                )

                db.execSQL("DROP TABLE temp_profile_settings")

                // Recreate hosts table without the old columns (encoding, font_size, color_scheme_id, del_key, font_family)
                // and add profile_id column. SQLite doesn't support DROP COLUMN before 3.35.0,
                // so we need to recreate the table.

                // Create new hosts table with correct schema
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hosts_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `nickname` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `hostname` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `host_key_algo` TEXT,
                        `last_connect` INTEGER NOT NULL,
                        `color` TEXT,
                        `use_keys` INTEGER NOT NULL,
                        `use_auth_agent` TEXT,
                        `post_login` TEXT,
                        `pubkey_id` INTEGER NOT NULL,
                        `want_session` INTEGER NOT NULL,
                        `compression` INTEGER NOT NULL,
                        `stay_connected` INTEGER NOT NULL,
                        `quick_disconnect` INTEGER NOT NULL,
                        `scrollback_lines` INTEGER NOT NULL,
                        `use_ctrl_alt_as_meta_key` INTEGER NOT NULL,
                        `jump_host_id` INTEGER,
                        `profile_id` INTEGER
                    )
                    """.trimIndent(),
                )

                // Copy data from old table to new table, mapping old columns to profile_id
                db.execSQL(
                    """
                    INSERT INTO `hosts_new` (
                        `id`, `nickname`, `protocol`, `username`, `hostname`, `port`,
                        `host_key_algo`, `last_connect`, `color`, `use_keys`, `use_auth_agent`,
                        `post_login`, `pubkey_id`, `want_session`, `compression`, `stay_connected`,
                        `quick_disconnect`, `scrollback_lines`, `use_ctrl_alt_as_meta_key`,
                        `jump_host_id`, `profile_id`
                    )
                    SELECT
                        h.id, h.nickname, h.protocol, h.username, h.hostname, h.port,
                        h.host_key_algo, h.last_connect, h.color, h.use_keys, h.use_auth_agent,
                        h.post_login, h.pubkey_id, h.want_session, h.compression, h.stay_connected,
                        h.quick_disconnect, h.scrollback_lines, h.use_ctrl_alt_as_meta_key,
                        h.jump_host_id,
                        COALESCE((
                            SELECT p.id FROM profiles p
                            WHERE p.color_scheme_id = h.color_scheme_id
                              AND p.font_size = h.font_size
                              AND p.del_key = h.del_key
                              AND p.encoding = h.encoding
                            LIMIT 1
                        ), 1) as profile_id
                    FROM hosts h
                    """.trimIndent(),
                )

                // Drop old table
                db.execSQL("DROP TABLE `hosts`")

                // Rename new table to hosts
                db.execSQL("ALTER TABLE `hosts_new` RENAME TO `hosts`")

                // Recreate indices
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_hosts_nickname` ON `hosts` (`nickname`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_hosts_protocol_username_hostname_port` ON `hosts` (`protocol`, `username`, `hostname`, `port`)")
            }
        }
    }
}
