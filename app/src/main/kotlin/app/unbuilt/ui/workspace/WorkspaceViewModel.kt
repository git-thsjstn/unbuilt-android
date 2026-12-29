package app.unbuilt.ui.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.data.Project
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.model.Category
import app.unbuilt.sync.badge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WorkspaceViewModel(private val c: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<Category?>(null)

    val state: StateFlow<WorkspaceState> = combine(
        c.projects.projects, query, category, c.vault.present, combine(c.projects.pendingSyncCount, c.syncStatus) { a, b -> a to b },
    ) { list, q, cat, keys, (pending, sync) ->
        WorkspaceState(
            projects = filter(list, q, cat),
            query = q, category = cat,
            sync = sync.badge(pending), pending = pending,
            hasClaudeKey = SecretKind.ANTHROPIC in keys,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkspaceState())

    fun setQuery(q: String) { query.value = q }
    fun setCategory(cat: Category?) { category.value = cat }
    fun favorite(id: String) = viewModelScope.launch { c.projects.toggleFavorite(id) }
    fun duplicate(id: String) = viewModelScope.launch { c.projects.duplicate(id) }
    fun rename(id: String, title: String) = viewModelScope.launch { c.projects.rename(id, title) }
    fun delete(id: String) = viewModelScope.launch { c.projects.delete(id) }
    fun thumb(p: Project) = c.projects.loadPhoto(p, maxSide = 512)

    companion object {
        /** Matches title, subject, parts and materials. */
        fun filter(list: List<Project>, q: String, cat: Category?): List<Project> {
            val needle = q.trim().lowercase()
            return list.filter { p ->
                (cat == null || p.category == cat) && (needle.isEmpty() || haystack(p).contains(needle))
            }
        }

        private fun haystack(p: Project) = buildString {
            append(p.title).append(' ').append(p.teardown.subject.name).append(' ').append(p.teardown.subject.commonName).append(' ')
            p.teardown.classification.ranks.forEach { append(it.name).append(' ') }
            p.teardown.parts.forEach { append(it.name).append(' ').append(it.material).append(' ').append(it.layer).append(' ') }
        }.lowercase()
    }
}
