package com.jss.bitchat.core.domain.service

/**
 * Abstracts Android foreground-service start/stop from feature modules so
 * `:feature:mesh` never depends on `:app`.
 */
interface MeshServiceLauncher {
    fun startMeshService()
    fun stopMeshService()
}
