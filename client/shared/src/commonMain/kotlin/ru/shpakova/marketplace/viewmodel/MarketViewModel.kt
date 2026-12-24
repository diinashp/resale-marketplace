package ru.shpakova.marketplace.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.shpakova.marketplace.SERVER_HOST
import ru.shpakova.marketplace.api.Api
import ru.shpakova.marketplace.api.ApiException
import ru.shpakova.marketplace.api.Login
import ru.shpakova.marketplace.api.PAGE_SIZE
import ru.shpakova.marketplace.model.CatalogFilter
import ru.shpakova.marketplace.model.Listing
import ru.shpakova.marketplace.model.Notification
import ru.shpakova.marketplace.model.Reservation
import kotlin.uuid.Uuid

enum class Screen(val title: String) {
    Catalog("Каталог"), Mine("Мои вещи"), Bookings("Брони"),
    Details("О товаре"), Create("Новая вещь"), Edit("Редактирование"), Notifications("Уведомления")
}

class MarketViewModel : ViewModel() {
    private val api = Api(SERVER_HOST)
    private var login: Login? = null
    private var userId: String? = null
    private var previousTab = Screen.Catalog
    private var page = 0
    private var reservationKey = ""
    private var editingId: String? = null
    private val knownTitles = mutableMapOf<String, String>()

    var screen by mutableStateOf(Screen.Catalog)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var signedIn by mutableStateOf(false)
        private set
    var listings by mutableStateOf(emptyList<Listing>())
        private set
    var catalogFilter by mutableStateOf(CatalogFilter())
        private set
    var more by mutableStateOf(false)
        private set
    var selected by mutableStateOf<Listing?>(null)
        private set
    var bookings by mutableStateOf(emptyList<Reservation>())
        private set
    var bookingDetails by mutableStateOf<Reservation?>(null)
        private set
    var notifications by mutableStateOf(emptyList<Notification>())
        private set
    var selling by mutableStateOf(false)
        private set
    var status by mutableStateOf("AVAILABLE")
        private set

    val needsLogin: Boolean
        get() = !signedIn && screen != Screen.Catalog && screen != Screen.Details

    var title by mutableStateOf("")
    var price by mutableStateOf("")
    var description by mutableStateOf("")

    init { refresh() }

    private fun runRequest(block: suspend () -> Unit) {
        if (loading) return
        loading = true
        error = null
        message = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.status == 401) clearSession()
                // После отказа следующая бронь — новая попытка. При тайм-ауте сохраняем ключ.
                if (screen == Screen.Details && e.status == 409) {
                    reservationKey = Uuid.random().toString()
                }
                error = when {
                    e.status == 0 && (screen == Screen.Create || screen == Screen.Edit) ->
                        "Нет ответа сервера. Перед повторной отправкой проверьте «Мои вещи» → «В продаже»."
                    screen == Screen.Edit && e.status in listOf(404, 409) ->
                        "Объявление уже недоступно. Вернитесь в «Мои вещи» и проверьте статус."
                    message != null && e.status != 401 ->
                        "Не удалось обновить список. Нажмите «Обновить»."
                    else -> e.message
                }
            } catch (e: Exception) {
                error = "Не удалось получить ответ. Проверьте подключение к серверу."
            } finally {
                loading = false
            }
        }
    }

    fun loginUrl(): String {
        val attempt = Login()
        login = attempt
        return attempt.url()
    }

    fun finishLogin(callback: String) {
        val attempt = login ?: return
        login = null
        runRequest {
            val account = attempt.finish(api, callback)
            if (userId != null && account != userId) {
                clearForm()
                if (screen == Screen.Edit) screen = Screen.Mine
            }
            userId = account
            signedIn = true
            load()
        }
    }

    private fun clearSession() {
        api.token = null
        signedIn = false
        login = null
        bookings = emptyList()
        bookingDetails = null
        notifications = emptyList()
        if (screen != Screen.Catalog) listings = emptyList()
        more = false
        knownTitles.clear()
        selling = false
        status = "AVAILABLE"
    }

    fun logout() {
        clearSession()
        userId = null
        clearForm()
        catalogFilter = CatalogFilter()
        open(Screen.Catalog)
    }

    fun open(next: Screen) {
        if (loading) return
        error = null
        message = null
        if (next == Screen.Notifications && screen != next) previousTab = screen
        screen = next
        listings = emptyList()
        bookings = emptyList()
        notifications = emptyList()
        more = false
        if (next == Screen.Create || next == Screen.Edit) return
        refresh()
    }

    fun back() = when (screen) {
        Screen.Create, Screen.Edit -> {
            if (screen == Screen.Edit && !loading && error == null) clearForm()
            open(Screen.Mine)
        }
        Screen.Notifications -> open(previousTab)
        else -> open(Screen.Catalog)
    }

    fun details(item: Listing) {
        selected = item
        reservationKey = Uuid.random().toString()
        open(Screen.Details)
    }

    fun applyFilter(filter: CatalogFilter) {
        catalogFilter = filter
        open(Screen.Catalog)
    }

    fun selectStatus(value: String) {
        status = value
        open(Screen.Mine)
    }

    fun showSales(value: Boolean) {
        selling = value
        open(Screen.Bookings)
    }

    fun refresh() = runRequest { load() }

    fun loadMore() = runRequest { load(page + 1) }

    private suspend fun load(number: Int = 0) {
        when (screen) {
            Screen.Catalog -> {
                val items = api.catalog(number, catalogFilter)
                listings = if (number == 0) items else (listings + items).distinctBy { it.id }
                more = items.size == PAGE_SIZE
            }
            Screen.Notifications -> if (signedIn) {
                val items = api.notifications(number)
                notifications = if (number == 0) items else (notifications + items).distinctBy { it.id }
                more = items.size == PAGE_SIZE
            }
            Screen.Details -> selected = api.listing(checkNotNull(selected).id)
            Screen.Mine -> if (signedIn) listings = api.myListings(status)
            Screen.Bookings -> if (signedIn) bookings = api.reservations(selling).sortedByDescending { it.createdAt }
            Screen.Create, Screen.Edit -> Unit
        }
        page = number
        for (item in listings) knownTitles[item.id] = item.title
    }

    private fun clearForm() {
        editingId = null
        title = ""
        price = ""
        description = ""
    }

    fun newListing() {
        if (editingId != null) clearForm()
        status = "AVAILABLE"
        open(Screen.Create)
    }

    fun editListing(item: Listing) {
        // После ошибки можно проверить список и вернуться к тем же правкам.
        if (editingId != item.id) {
            editingId = item.id
            title = item.title
            description = item.description
            price = item.price.replace('.', ',')
        }
        open(Screen.Edit)
    }

    fun saveListing() = runRequest {
        val item = api.saveListing(editingId, title.trim(), description.trim(), price.trim())
        message = if (editingId == null) "Объявление опубликовано" else "Изменения сохранены"
        clearForm()
        status = "AVAILABLE"
        screen = Screen.Mine
        listings = listOf(item)
        load()
    }

    fun deleteListing(item: Listing) = runRequest {
        api.deleteListing(item.id)
        listings = listings.filterNot { it.id == item.id }
        message = "Объявление перенесено в «Удалённые»"
        load()
    }

    fun restoreListing(item: Listing) = runRequest {
        api.restoreListing(item.id)
        listings = listings.filterNot { it.id == item.id }
        message = "Объявление снова в продаже"
        load()
    }

    fun reserve() = runRequest {
        val item = checkNotNull(selected)
        val current = api.listing(item.id)
        if (current != item) {
            selected = current
            message = "Продавец изменил объявление. Проверьте данные перед бронированием."
            return@runRequest
        }
        val booking = api.reserve(item.id, reservationKey)
        knownTitles[item.id] = item.title
        selling = false
        screen = Screen.Bookings
        bookings = listOf(booking)
        message = "Вещь забронирована"
        load()
    }

    fun itemTitle(listingId: String): String =
        knownTitles[listingId] ?: "Товар № ${listingId.take(8)}"

    fun showBooking(id: String) = runRequest {
        val current = api.reservation(id)
        bookings = bookings.map { if (it.id == id) current else it }
        bookingDetails = current
    }

    fun closeBooking() {
        bookingDetails = null
    }

    fun changeBooking(item: Reservation, received: Boolean) = runRequest {
        if (received) api.confirm(item.id) else api.cancel(item.id)
        message = if (received) "Получение подтверждено" else "Бронь отменена"
        val status = if (received) "COMPLETED" else "CANCELLED"
        bookings = bookings.map { if (it.id == item.id) it.copy(status = status) else it }
        load()
    }

    override fun onCleared() {
        api.client.close()
    }
}
