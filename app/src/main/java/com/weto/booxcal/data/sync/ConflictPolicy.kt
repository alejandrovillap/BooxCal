package com.weto.booxcal.data.sync

/** Lo que el motor necesita saber de la fila local para decidir. */
data class LocalState(
    val dirty: Boolean,
    val deleted: Boolean,
    val updatedAt: Long,
    /** La fila está en la colección que se está bajando (no la mudaron a otra). */
    val inPulledCollection: Boolean,
)

enum class RemoteAction {
    /** Nada que hacer. */
    IGNORE,

    /** No existe aquí: se crea. */
    INSERT,

    /** La versión del servidor sustituye a la local. */
    APPLY,

    /** Cambió en los dos sitios y la local es más reciente: se subirá. */
    KEEP_LOCAL,

    /** Se borra la fila local. */
    DELETE_LOCAL,

    /** Borrado allí, editado aquí: se olvida la correspondencia y se vuelve a crear. */
    DETACH,
}

/**
 * Lo que llega ya está aplicado: la misma versión, sin cambios aquí. Las tareas
 * se piden con margen, así que las recientes vuelven a venir en cada bajada.
 */
fun isAlreadyApplied(local: LocalState?, remoteDeleted: Boolean, sameVersion: Boolean): Boolean =
    local != null && sameVersion && !remoteDeleted &&
        !local.dirty && !local.deleted && local.inPulledCollection

/**
 * Qué hacer con un cambio que llega del servidor. Función pura: aquí se decide
 * qué versión sobrevive, y un error significa perder datos del usuario.
 */
fun resolveRemote(
    local: LocalState?,
    remoteDeleted: Boolean,
    remoteUpdatedAt: Long,
    /** El etag es el de la última vez: allí no ha cambiado nada desde entonces. */
    sameVersion: Boolean,
): RemoteAction = when {
    local == null -> if (remoteDeleted) RemoteAction.IGNORE else RemoteAction.INSERT

    // Al mudar algo de colección, la de origen lo anuncia como borrado.
    remoteDeleted && !local.inPulledCollection -> RemoteAction.IGNORE
    remoteDeleted && local.dirty && !local.deleted -> RemoteAction.DETACH
    remoteDeleted -> RemoteAction.DELETE_LOCAL

    // El eco de nuestra última subida no puede pisar una edición posterior.
    local.dirty && sameVersion -> RemoteAction.IGNORE
    local.dirty && local.updatedAt > remoteUpdatedAt -> RemoteAction.KEEP_LOCAL
    else -> RemoteAction.APPLY
}
