package com.scanfi.app.feature.projects

import com.scanfi.app.core.data.db.PageSearchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config
import android.os.Looper
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProjectsSearchTest {

    private val hit = PageSearchRow("page-1", "proj-1", "Chemistry", "Page 3", 2, "المحاضرة الأولى")

    @Test
    fun typingSearchesAndShowsTheHits() = runBlocking {
        val repo = FakeProjectRepository(hits = listOf(hit))
        val vm = ProjectsViewModel(repo)
        // The flow only runs while something collects it, as it would on screen.
        val job = launch { vm.uiState.collect {} }
        try {
            vm.setQuery("محاضرة")
            withTimeout(5_000) { while (vm.uiState.value.hits.isEmpty()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60)); delay(20) } }
            assertEquals(listOf(hit), vm.uiState.value.hits)
            assertTrue("the query must be passed through normalized", repo.queries.isNotEmpty())
        } finally {
            job.cancel()
        }
    }

    @Test
    fun oneCharacterDoesNotSearchEverything() = runBlocking {
        val repo = FakeProjectRepository(hits = listOf(hit))
        val vm = ProjectsViewModel(repo)
        val job = launch { vm.uiState.collect {} }
        try {
            vm.setQuery("م")
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            assertTrue("a single character must not run a search", repo.queries.isEmpty())
            assertTrue(vm.uiState.value.hits.isEmpty())
        } finally {
            job.cancel()
        }
    }

    @Test
    fun aBrokenSearchDoesNotCrashTheScreen() = runBlocking {
        val repo = FakeProjectRepository(failSearch = true)
        val vm = ProjectsViewModel(repo)
        val job = launch { vm.uiState.collect {} }
        try {
            vm.setQuery("محاضرة")
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
            assertTrue("a failed search leaves an empty list, not a crash", vm.uiState.value.hits.isEmpty())
        } finally {
            job.cancel()
        }
    }
}
