/*
 * ConnectBot: simple, powerful, open-source SSH client for Android
 * Copyright 2026 Kenny Root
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

import org.connectbot.data.entity.Host
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Portable host profile document.
 *
 * Unlike [HostConfigJson], which is a full database export keyed by UUIDs, this
 * format is meant to be hand-authored and shared:
 *
 * ```json
 * {
 *   "format": "connectbot-ssh-profiles",
 *   "version": 1,
 *   "profiles": [
 *     {"nickname": "alpha", "hostname": "198.51.100.10", "username": "user"}
 *   ]
 * }
 * ```
 *
 * A bare JSON array of profile objects is also accepted. Unknown fields are
 * ignored so newer documents stay importable. Keys are deliberately not part of
 * this format; imported hosts use the default "any key" association.
 */
data class SshProfile(
    val nickname: String,
    val protocol: String,
    val hostname: String,
    val port: Int,
    val username: String,
    val color: String?,
    val compression: Boolean,
    val postLogin: String?,
    val useKeys: Boolean,
)

/** Aggregated result of importing a portable profile document. */
data class SshProfileImportCounts(
    val imported: Int,
    val skipped: Int,
    val total: Int,
)

class SshProfileException(message: String) : Exception(message)

object SshProfileJson {
    const val FORMAT = "connectbot-ssh-profiles"
    const val VERSION = 1
    const val MAX_PROFILES = 1000

    private const val MAX_NICKNAME = 200
    private const val MAX_HOSTNAME = 255
    private const val MAX_USERNAME = 128
    private const val MAX_POST_LOGIN = 4096

    private val COLOR_PATTERN = Regex("^#[0-9A-Fa-f]{6}$")
    private val SUPPORTED_PROTOCOLS = setOf("ssh", "mosh", "telnet")
    private val DEFAULT_PORTS = mapOf("ssh" to 22, "mosh" to 22, "telnet" to 23)

    /** True when [json] looks like this format rather than a database export. */
    fun isProfileDocument(json: String): Boolean {
        val trimmed = json.trimStart()
        if (trimmed.startsWith("[")) return true
        if (!trimmed.startsWith("{")) return false
        return try {
            JSONObject(trimmed).optString("format") == FORMAT
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Parse a portable profile document.
     *
     * @throws SshProfileException when the document or any profile is invalid.
     */
    fun parse(json: String): List<SshProfile> {
        val root = json.trim()
        if (root.isEmpty()) throw SshProfileException("profile document is empty")

        val array = if (root.startsWith("[")) {
            try {
                JSONArray(root)
            } catch (e: Exception) {
                throw SshProfileException("invalid JSON array: ${e.message}")
            }
        } else {
            val obj = try {
                JSONObject(root)
            } catch (e: Exception) {
                throw SshProfileException("invalid JSON object: ${e.message}")
            }
            val format = obj.optString("format", "")
            if (format != FORMAT) {
                throw SshProfileException("unexpected format \"$format\" (expected \"$FORMAT\")")
            }
            val version = obj.optInt("version", VERSION)
            if (version != VERSION) {
                throw SshProfileException("unsupported profile version $version (expected $VERSION)")
            }
            obj.optJSONArray("profiles") ?: throw SshProfileException("missing \"profiles\" array")
        }

        if (array.length() == 0) throw SshProfileException("document contains no profiles")
        if (array.length() > MAX_PROFILES) {
            throw SshProfileException("too many profiles (${array.length()}, maximum $MAX_PROFILES)")
        }

        return (0 until array.length()).map { index -> parseProfile(array.optJSONObject(index), index) }
    }

    private fun parseProfile(obj: JSONObject?, index: Int): SshProfile {
        val position = index + 1
        if (obj == null) throw SshProfileException("profile $position is not an object")

        val protocol = obj.string("protocol", position, "ssh").lowercase()
        if (protocol !in SUPPORTED_PROTOCOLS) {
            throw SshProfileException("profile $position: unsupported protocol \"$protocol\" (ssh, mosh, telnet)")
        }

        val hostname = obj.string("hostname", position, "").trim()
        if (hostname.isEmpty()) throw SshProfileException("profile $position: \"hostname\" is required")
        if (hostname.length > MAX_HOSTNAME) {
            throw SshProfileException("profile $position: \"hostname\" is too long (max $MAX_HOSTNAME)")
        }

        val defaultPort = DEFAULT_PORTS.getValue(protocol)
        val port = obj.int("port", position, defaultPort)
        if (port !in 1..65535) throw SshProfileException("profile $position: \"port\" must be 1-65535")

        val username = obj.string("username", position, "").trim()
        if (username.length > MAX_USERNAME) {
            throw SshProfileException("profile $position: \"username\" is too long (max $MAX_USERNAME)")
        }

        val nickname = obj.string("nickname", position, "").trim().ifEmpty {
            defaultNickname(protocol, username, hostname, port, defaultPort)
        }
        if (nickname.length > MAX_NICKNAME) {
            throw SshProfileException("profile $position: \"nickname\" is too long (max $MAX_NICKNAME)")
        }

        val color = obj.string("color", position, "").trim().ifEmpty { null }?.also {
            if (!COLOR_PATTERN.matches(it)) {
                throw SshProfileException("profile $position: \"color\" must be #RRGGBB")
            }
        }

        val postLogin = obj.string("postLogin", position, "").trim().ifEmpty { null }?.also {
            if (it.length > MAX_POST_LOGIN) {
                throw SshProfileException("profile $position: \"postLogin\" is too long (max $MAX_POST_LOGIN)")
            }
        }

        return SshProfile(
            nickname = nickname,
            protocol = protocol,
            hostname = hostname,
            port = port,
            username = username,
            color = color,
            compression = obj.bool("compression", position, false),
            postLogin = postLogin,
            useKeys = obj.bool("useKeys", position, true, alias = "use_keys"),
        )
    }

    private fun defaultNickname(
        protocol: String,
        username: String,
        hostname: String,
        port: Int,
        defaultPort: Int,
    ): String {
        val user = if (protocol == "ssh" || protocol == "mosh") username else ""
        val base = if (user.isEmpty()) hostname else "$user@$hostname"
        return if (port == defaultPort) base else "$base:$port"
    }

    /** Map a parsed profile onto a new host row with application defaults. */
    fun toHost(profile: SshProfile): Host = Host(
        id = UUID.randomUUID(),
        nickname = profile.nickname,
        protocol = profile.protocol,
        username = profile.username,
        hostname = profile.hostname,
        port = profile.port,
        color = profile.color,
        compression = profile.compression,
        postLogin = profile.postLogin,
        useKeys = profile.useKeys,
    )

    private fun JSONObject.string(key: String, position: Int, fallback: String): String = when {
        !has(key) || isNull(key) -> fallback
        else -> try {
            getString(key)
        } catch (_: Exception) {
            throw SshProfileException("profile $position: \"$key\" must be a string")
        }
    }

    private fun JSONObject.int(key: String, position: Int, fallback: Int): Int {
        if (!has(key) || isNull(key)) return fallback
        val value = opt(key)
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
                ?: throw SshProfileException("profile $position: \"$key\" must be a number")
            else -> throw SshProfileException("profile $position: \"$key\" must be a number")
        }
    }

    private fun JSONObject.bool(key: String, position: Int, fallback: Boolean, alias: String? = null): Boolean {
        val actualKey = when {
            has(key) -> key
            alias != null && has(alias) -> alias
            else -> return fallback
        }
        if (isNull(actualKey)) return fallback
        val value = opt(actualKey)
        return when (value) {
            is Boolean -> value
            is String -> when (value.trim().lowercase()) {
                "true", "yes", "1" -> true
                "false", "no", "0" -> false
                else -> throw SshProfileException("profile $position: \"$actualKey\" must be a boolean")
            }
            else -> throw SshProfileException("profile $position: \"$actualKey\" must be a boolean")
        }
    }
}
