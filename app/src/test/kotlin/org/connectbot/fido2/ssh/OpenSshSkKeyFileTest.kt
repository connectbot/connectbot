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

package org.connectbot.fido2.ssh

import org.connectbot.data.entity.Fido2Transport
import org.connectbot.data.entity.KeyStorageType
import org.connectbot.sshlib.sk.SkAlgorithm
import org.connectbot.util.PubkeyConstants
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64

class OpenSshSkKeyFileTest {
    @Test
    fun parsesOpenSshEd25519SkKeyFile() {
        val key = OpenSshSkKeyFile.parse(ED25519_SK1)

        assertEquals(SkAlgorithm.ED25519, key.algorithm)
        assertEquals("ssh:", key.application)
        assertEquals("ED25519-SK test key #1", key.comment)
        assertEquals(OpenSshSkKey.FLAG_USER_PRESENCE_REQUIRED, key.flags)
        assertTrue(key.userPresenceRequired)
        assertFalse(key.userVerificationRequired)
        assertFalse(key.isResident)
        assertEquals(64, key.keyHandle.size)
        assertEquals(32, key.rawPublicKey.size)
        assertArrayEquals(Base64.getDecoder().decode(ED25519_SK1_PUB), key.publicKeyBlob)
    }

    @Test
    fun parsesOpenSshEcdsaSkKeyFile() {
        val key = OpenSshSkKeyFile.parse(ECDSA_SK1)

        assertEquals(SkAlgorithm.ECDSA_P256, key.algorithm)
        assertEquals("ECDSA-SK test key #1", key.comment)
        assertEquals(65, key.rawPublicKey.size)
        assertArrayEquals(Base64.getDecoder().decode(ECDSA_SK1_PUB), key.publicKeyBlob)
    }

    @Test
    fun decryptsPassphraseProtectedKeyFiles() {
        for ((file, plain) in listOf(ED25519_SK1_PW to ED25519_SK1, ECDSA_SK1_PW to ECDSA_SK1)) {
            assertTrue(OpenSshSkKeyFile.isEncrypted(file))
            assertEquals(OpenSshSkKeyFile.skAlgorithm(plain), OpenSshSkKeyFile.skAlgorithm(file))
            assertThrows(OpenSshSkPassphraseException::class.java) { OpenSshSkKeyFile.parse(file) }
            assertThrows(OpenSshSkPassphraseException::class.java) { OpenSshSkKeyFile.parse(file, "wrong") }

            val decrypted = OpenSshSkKeyFile.parse(file, PASSPHRASE)
            val expected = OpenSshSkKeyFile.parse(plain)
            assertArrayEquals(expected.keyHandle, decrypted.keyHandle)
            assertArrayEquals(expected.publicKeyBlob, decrypted.publicKeyBlob)
            assertEquals(expected.flags, decrypted.flags)
        }
    }

    @Test
    fun readsKeyGenerationOptions() {
        val flags = OpenSshSkKey.FLAG_USER_VERIFICATION_REQUIRED or OpenSshSkKey.FLAG_RESIDENT_KEY
        val key = OpenSshSkKeyFile.parse(ed25519File(application = "ssh:work", flags = flags))

        assertEquals("ssh:work", key.application)
        assertFalse(key.userPresenceRequired)
        assertTrue(key.userVerificationRequired)
        assertTrue(key.isResident)
    }

    @Test
    fun rejectsOtherKeysAndMalformedFiles() {
        assertNull(OpenSshSkKeyFile.skAlgorithm("not a key"))
        assertNull(OpenSshSkKeyFile.skAlgorithm(ED25519_SOFTWARE_KEY))
        assertThrows(IllegalArgumentException::class.java) { OpenSshSkKeyFile.parse(ED25519_SOFTWARE_KEY) }

        val lines = ECDSA_SK1.lines()
        val truncated = (lines.take(3) + lines.last()).joinToString("\n")
        assertThrows(IllegalArgumentException::class.java) { OpenSshSkKeyFile.parse(truncated) }

        // The public key in the header must match the one in the private section.
        val mismatched = ed25519File(outerApplication = "ssh:other")
        assertThrows(IllegalArgumentException::class.java) { OpenSshSkKeyFile.parse(mismatched) }
    }

    @Test
    fun convertsToSecurityKeyEntry() {
        val key = OpenSshSkKeyFile.parse(ed25519File(application = "ssh:work", flags = 0))
        val pubkey = key.toPubkey("laptop", Fido2Transport.NFC, createdDate = 7)

        assertEquals("laptop", pubkey.nickname)
        assertEquals(PubkeyConstants.KEY_TYPE_SK_ED25519, pubkey.type)
        assertEquals(KeyStorageType.FIDO2_RESIDENT_KEY, pubkey.storageType)
        assertTrue(pubkey.isFido2)
        assertNull(pubkey.privateKey)
        assertArrayEquals(key.publicKeyBlob, pubkey.publicKey)
        assertArrayEquals(key.keyHandle, pubkey.credentialId)
        assertEquals("ssh:work", pubkey.fido2RpId)
        assertEquals(Fido2Transport.NFC, pubkey.fido2Transport)
        assertEquals(0, pubkey.fido2Flags)
        assertEquals(PubkeyConstants.KEY_TYPE_SK_ECDSA, SkAlgorithm.ECDSA_P256.storedKeyType)
    }

    private fun DataOutputStream.string(value: ByteArray) {
        writeInt(value.size)
        write(value)
    }

    private fun DataOutputStream.string(value: String) = string(value.toByteArray())

    private fun bytes(block: DataOutputStream.() -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).block()
        return out.toByteArray()
    }

    /** Build an unencrypted sk-ssh-ed25519 key file the way ssh-keygen lays it out. */
    private fun ed25519File(
        application: String = "ssh:",
        flags: Int = OpenSshSkKey.FLAG_USER_PRESENCE_REQUIRED,
        outerApplication: String = application,
    ): String {
        val rawKey = ByteArray(32) { it.toByte() }
        fun blob(app: String) = bytes {
            string(SkAlgorithm.ED25519.sshName)
            string(rawKey)
            string(app)
        }
        var privateSection = bytes {
            writeInt(0x01020304)
            writeInt(0x01020304)
            write(blob(application))
            writeByte(flags)
            string(ByteArray(64) { 0x55 })
            string(ByteArray(0))
            string("generated")
        }
        var pad = 1
        while (privateSection.size % 8 != 0) privateSection += (pad++).toByte()
        val file = bytes {
            write("openssh-key-v1\u0000".toByteArray())
            string("none")
            string("none")
            string(ByteArray(0))
            writeInt(1)
            string(blob(outerApplication))
            string(privateSection)
        }
        val body = Base64.getEncoder().encodeToString(file).chunked(70).joinToString("\n")
        return "-----BEGIN OPENSSH PRIVATE KEY-----\n$body\n-----END OPENSSH PRIVATE KEY-----\n"
    }

    // Key files below are from OpenSSH's regress/unittests/sshkey/testdata (BSD licence).
    companion object {
        internal const val PASSPHRASE = "mekmitasdigoat"

        internal val ED25519_SK1 = """
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAASgAAABpzay1zc2
            gtZWQyNTUxOUBvcGVuc3NoLmNvbQAAACAhaP5OS1PPOt7uumAvXlDtte9EHbqIT1EZEJ2y
            2v3XMwAAAARzc2g6AAAAuBocY6UaHGOlAAAAGnNrLXNzaC1lZDI1NTE5QG9wZW5zc2guY2
            9tAAAAICFo/k5LU8863u66YC9eUO2170QduohPURkQnbLa/dczAAAABHNzaDoBAAAAQJYq
            lGHhFoA25/q8X/rdTqDAb7dhqs4ehhd/w8x99CwiIWj+TktTzzre7rpgL15Q7bXvRB26iE
            9RGRCdstr91zMAAAAAAAAAFkVEMjU1MTktU0sgdGVzdCBrZXkgIzEBAgM=
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()

        private const val ED25519_SK1_PUB =
            "AAAAGnNrLXNzaC1lZDI1NTE5QG9wZW5zc2guY29tAAAAICFo/k5LU8863u66YC9eUO2170QduohPURkQnbLa/dczAAAABHNzaDo="

        internal val ED25519_SK1_PW = """
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAACmFlczI1Ni1jdHIAAAAGYmNyeXB0AAAAGAAAABDr5R9Yf/
            ucEh0Ns6c34tcIAAAAEAAAAAEAAABKAAAAGnNrLXNzaC1lZDI1NTE5QG9wZW5zc2guY29t
            AAAAICFo/k5LU8863u66YC9eUO2170QduohPURkQnbLa/dczAAAABHNzaDoAAADA2T6owx
            OSgKz4DvLnS3UJ/renbuew5mbkIWB1/y8xd3y5Usm08iUCAlKxep9dVRQvmyoTrc/7rHOM
            DkokNw+WgKambnlYT/9QfqViZ9iCBtbdmhLM6ksUCgQefvquRyXoJxlWstjXUll6Ru+ZbT
            H//Ss8C1bYtAiXR68OQ+rhDrvQxA9P8J1sGIlkuV3h8YXddSpyBW2Sn0LTHHBXYZo86cXZ
            G4Lnc8aGYm65eqdHgkfRmht3eS8DTdzEBfBNH5Ml
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()

        private val ECDSA_SK1 = """
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAfwAAACJzay1lY2
            RzYS1zaGEyLW5pc3RwMjU2QG9wZW5zc2guY29tAAAACG5pc3RwMjU2AAAAQQRnVT5Cji1D
            Ge2+q2X0vATh6LYnODV+DJrshJorr5GnipW29RfuaDXs0WB6XBej9dOLazVRDjQrtV19Qg
            O6cfkFAAAABHNzaDoAAAGQuPdnP7j3Zz8AAAAic2stZWNkc2Etc2hhMi1uaXN0cDI1NkBv
            cGVuc3NoLmNvbQAAAAhuaXN0cDI1NgAAAEEEZ1U+Qo4tQxntvqtl9LwE4ei2Jzg1fgya7I
            SaK6+Rp4qVtvUX7mg17NFgelwXo/XTi2s1UQ40K7VdfUIDunH5BQAAAARzc2g6AQAAAOMt
            LS0tLUJFR0lOIEVDIFBSSVZBVEUgS0VZLS0tLS0KTUhjQ0FRRUVJRURmVFB4YzA0alN5Zk
            Z5NlhoV1pTVlpzcnU5ZFlaSVpTOWhjeVFhcDlVT29Bb0dDQ3FHU000OQpBd0VIb1VRRFFn
            QUVaMVUrUW80dFF4bnR2cXRsOUx3RTRlaTJKemcxZmd5YTdJU2FLNitScDRxVnR2VVg3bW
            cxCjdORmdlbHdYby9YVGkyczFVUTQwSzdWZGZVSUR1bkg1QlE9PQotLS0tLUVORCBFQyBQ
            UklWQVRFIEtFWS0tLS0tCgAAAAAAAAAURUNEU0EtU0sgdGVzdCBrZXkgIzEBAgMEBQ==
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()

        private const val ECDSA_SK1_PUB =
            "AAAAInNrLWVjZHNhLXNoYTItbmlzdHAyNTZAb3BlbnNzaC5jb20AAAAIbmlzdHAyNTYAAABBBGdVPkKOLUMZ7b6rZfS8BOHotic4NX4MmuyEmiuvkaeKlbb1F+5oNezRYHpcF6P104trNVEONCu1XX1CA7px+QUAAAAEc3NoOg=="

        private val ECDSA_SK1_PW = """
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAACmFlczI1Ni1jdHIAAAAGYmNyeXB0AAAAGAAAABB6vcJVx2
            cPc7yYRROup8VnAAAAEAAAAAEAAAB/AAAAInNrLWVjZHNhLXNoYTItbmlzdHAyNTZAb3Bl
            bnNzaC5jb20AAAAIbmlzdHAyNTYAAABBBGdVPkKOLUMZ7b6rZfS8BOHotic4NX4MmuyEmi
            uvkaeKlbb1F+5oNezRYHpcF6P104trNVEONCu1XX1CA7px+QUAAAAEc3NoOgAAAZBrvCxe
            xFz0bvzXwaPhrUHBeNCoZy/wNKDx0kxlxUPuA+lgOvy5l3lT3yxxd0qj5PQB+NTcuz8AAE
            1f7aSWQNZSifox3COsBGoHV9C8i+glcxiBKheAZD+EBnRGjG8kbcaLhuYDW/I39qNe8lHW
            YSDjmvsT55Hy0IAtVRAXizDoXKNdFPTZisC67WyOSJ3ED7Fy4bfT4ApbvhoFTwjikZBEhy
            LOad1sbJa4eT19TsskYfQdnJf8sjAmCMOZY4ZV0FiNW5XZOp8nIal1oyULPfzTAm6oaeFN
            0ImCSU3U8h4wUQ8q/3XvBWtTKycZaoou0AwPoP0QN95Ywte7FHezNPb/n8KD7k0S6h9XAX
            UcBeCe5NHyov/0ZzA2p737hzm3w+MXGOboTQMu8WFXeGh4m7QH2o8ZJdgBhM5JF17uii+Q
            ppGoPWHf33MXwB3wxWmKZ0ua0f9AVLkQ2DfFszUoBJE/kcHRd4kj4Q4FWXeMBN0GoH8gdE
            gRWIlxn2/FAOce/BFPzzdP87H0jwz7SdcuVO1L
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()

        private val ED25519_SOFTWARE_KEY = """
            -----BEGIN OPENSSH PRIVATE KEY-----
            b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW
            QyNTUxOQAAACBThupGO0X+FLQhbz8CoKPwc7V3JNsQuGtlsgN+F7SMGQAAAJjnj4Ao54+A
            KAAAAAtzc2gtZWQyNTUxOQAAACBThupGO0X+FLQhbz8CoKPwc7V3JNsQuGtlsgN+F7SMGQ
            AAAED3KgoDbjR54V7bdNpfKlQY5m20UK1QaHytkCR+6rZEDFOG6kY7Rf4UtCFvPwKgo/Bz
            tXck2xC4a2WyA34XtIwZAAAAE0VEMjU1MTkgdGVzdCBrZXkgIzEBAg==
            -----END OPENSSH PRIVATE KEY-----
        """.trimIndent()
    }
}
