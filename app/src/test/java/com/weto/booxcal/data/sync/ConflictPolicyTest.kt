package com.weto.booxcal.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictPolicyTest {

    private fun local(
        dirty: Boolean = false,
        deleted: Boolean = false,
        updatedAt: Long = 100,
        here: Boolean = true,
    ) = LocalState(dirty, deleted, updatedAt, here)

    private fun resolve(
        local: LocalState?,
        remoteDeleted: Boolean = false,
        remoteUpdatedAt: Long = 100,
        sameVersion: Boolean = false,
    ) = resolveRemote(local, remoteDeleted, remoteUpdatedAt, sameVersion)

    @Test
    fun `lo que no existe aqui se crea, salvo que venga borrado`() {
        assertEquals(RemoteAction.INSERT, resolve(null))
        assertEquals(RemoteAction.IGNORE, resolve(null, remoteDeleted = true))
    }

    @Test
    fun `sin cambios locales manda el servidor`() {
        assertEquals(RemoteAction.APPLY, resolve(local(updatedAt = 200), remoteUpdatedAt = 100))
    }

    @Test
    fun `una edicion local vieja no pisa otra mas nueva del servidor`() {
        assertEquals(RemoteAction.APPLY, resolve(local(dirty = true, updatedAt = 100), remoteUpdatedAt = 200))
    }

    @Test
    fun `una edicion local mas nueva se conserva`() {
        assertEquals(RemoteAction.KEEP_LOCAL, resolve(local(dirty = true, updatedAt = 200), remoteUpdatedAt = 100))
    }

    @Test
    fun `el eco de la ultima subida no pisa una edicion posterior aunque el reloj atrase`() {
        assertEquals(
            RemoteAction.IGNORE,
            resolve(local(dirty = true, updatedAt = 100), remoteUpdatedAt = 200, sameVersion = true),
        )
    }

    @Test
    fun `borrado alli`() {
        assertEquals(RemoteAction.DELETE_LOCAL, resolve(local(), remoteDeleted = true))
        assertEquals(RemoteAction.DETACH, resolve(local(dirty = true), remoteDeleted = true))
        assertEquals(RemoteAction.DELETE_LOCAL, resolve(local(dirty = true, deleted = true), remoteDeleted = true))
    }

    @Test
    fun `el borrado que anuncia la coleccion de origen tras una mudanza se ignora`() {
        assertEquals(RemoteAction.IGNORE, resolve(local(here = false), remoteDeleted = true))
    }

    @Test
    fun `lo que vuelve a venir sin cambios no se reaplica`() {
        assertTrue(isAlreadyApplied(local(), remoteDeleted = false, sameVersion = true))
    }

    @Test
    fun `lo nuevo, lo editado, lo borrado y lo mudado si se procesa`() {
        assertFalse(isAlreadyApplied(null, remoteDeleted = false, sameVersion = false))
        assertFalse(isAlreadyApplied(local(), remoteDeleted = false, sameVersion = false))
        assertFalse(isAlreadyApplied(local(), remoteDeleted = true, sameVersion = true))
        assertFalse(isAlreadyApplied(local(dirty = true), remoteDeleted = false, sameVersion = true))
        assertFalse(isAlreadyApplied(local(here = false), remoteDeleted = false, sameVersion = true))
    }
}
