package com.flowreel.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flowreel.core.database.dao.CreatorDao
import com.flowreel.core.database.entity.CreatorEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Instrumented tests compile through DEX, which rejects `backtick names` below API 30, so these use camelCase.
@RunWith(AndroidJUnit4::class)
class CreatorDaoTest {

    private lateinit var db: FlowreelDatabase
    private lateinit var dao: CreatorDao

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FlowreelDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.creatorDao()
    }

    @After
    fun close() = db.close()

    private fun creator(id: String, subscribed: Boolean) = CreatorEntity(
        id = id, name = "name-$id", avatarUrl = "", bannerUrl = null, subscriberCount = 0,
        verified = false, description = "", isSubscribed = subscribed, fetchedAt = 0,
    )

    @Test
    fun replaceSubscriptionsDropsACreatorTheServerNoLongerLists() = runBlocking {
        dao.upsert(creator("a", subscribed = true))
        dao.upsert(creator("b", subscribed = true))

        // The server says only "b" remains (a was unfollowed on another device).
        dao.replaceSubscriptions(listOf(creator("b", subscribed = true)))

        assertThat(dao.observeSubscribed().first().map { it.id }).containsExactly("b")
        // "a" stays cached — it may still be shown elsewhere — but no longer reads as followed.
        assertThat(dao.getById("a")?.isSubscribed).isFalse()
    }

    @Test
    fun replaceSubscriptionsLeavesCachedNonSubscribedCreatorsAlone() = runBlocking {
        dao.upsert(creator("seen-in-a-video", subscribed = false))

        dao.replaceSubscriptions(listOf(creator("b", subscribed = true)))

        assertThat(dao.getById("seen-in-a-video")).isNotNull()
        assertThat(dao.getById("seen-in-a-video")?.isSubscribed).isFalse()
    }

    @Test
    fun replacingWithAnEmptyListClearsEverySubscription() = runBlocking {
        dao.upsert(creator("a", subscribed = true))

        dao.replaceSubscriptions(emptyList())

        assertThat(dao.observeSubscribed().first()).isEmpty()
    }

    @Test
    fun setSubscribedFlipsOnlyTheFlag() = runBlocking {
        dao.upsert(creator("a", subscribed = false))

        dao.setSubscribed("a", true)

        val after = dao.getById("a")
        assertThat(after?.isSubscribed).isTrue()
        assertThat(after?.name).isEqualTo("name-a")
    }
}
