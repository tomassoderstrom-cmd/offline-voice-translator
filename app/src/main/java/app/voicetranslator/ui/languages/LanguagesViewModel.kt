package app.voicetranslator.ui.languages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.voicetranslator.packs.CatalogState
import app.voicetranslator.packs.PackManager
import app.voicetranslator.packs.PackState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LanguagesViewModel(private val packs: PackManager) : ViewModel() {
    val catalog: StateFlow<CatalogState> = packs.catalog
    val items: StateFlow<List<PackState>> =
        packs.packs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { packs.refreshCatalog() }
    }

    fun install(lang: String) = packs.install(lang)
    fun cancel(lang: String) = packs.cancel(lang)
    fun delete(lang: String) {
        viewModelScope.launch { packs.delete(lang) }
    }
}
