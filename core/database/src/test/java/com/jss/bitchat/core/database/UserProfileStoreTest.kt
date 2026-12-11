package com.jss.bitchat.core.database

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserProfileStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `profile updates persist and blank fields fall back safely`(): Unit = runBlocking {
        val file = File(temporaryFolder.root, "profile.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = UserProfileStore(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        )

        val initial = store.currentProfile()
        assertThat(initial.campus).isEqualTo("JSSATE Bengaluru")

        store.updateProfile(
            displayName = "Shreya RH",
            department = "ISE · Year 3",
            role = "CR",
            campus = "JSSATE Bengaluru"
        )

        val updated = store.currentProfile()
        scope.cancel()
        scope.coroutineContext[Job]?.join()

        assertThat(updated.displayName).isEqualTo("Shreya RH")
        assertThat(updated.department).isEqualTo("ISE · Year 3")
        assertThat(updated.role).isEqualTo("CR")
    }
}
