package dev.kinetic.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.designsystem.KineticRefresh
import dev.kinetic.local.SyncTrigger
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(private val sync: SyncTrigger) : ViewModel() {
    val busy: StateFlow<String?> = sync.busy
    suspend fun refresh(): String = sync.refresh()
}

/** Wraps a scrolling screen so pulling down syncs the latest data from Google Health. */
@Composable
fun PullToSync(modifier: Modifier = Modifier, vm: SyncViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    KineticRefresh({ vm.refresh() }, modifier) { content() }
}
