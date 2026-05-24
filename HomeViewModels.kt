package com.electronicsystem.app.ui.home

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.electronicsystem.app.data.models.Product
import com.electronicsystem.app.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Home Dashboard UI State
 */
sealed class HomeState {
    object Loading : HomeState()
    data class Success(
        val featuredProducts: List<Product> = emptyList(),
        val latestProducts: List<Product> = emptyList()
    ) : HomeState()
    data class Error(val message: String) : HomeState()
}

/**
 * Home Dashboard ViewModel
 * 
 * Manages:
 * - Featured products carousel
 * - Latest products
 * - Search functionality
 * - Category navigation
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val productRepository: ProductRepository
) : ViewModel() {

    private val _homeState = MutableLiveData<HomeState>(HomeState.Loading)
    val homeState: LiveData<HomeState> = _homeState

    private val _searchQuery = MutableLiveData<String>("")
    val searchQuery: LiveData<String> = _searchQuery

    private val _selectedCategory = MutableLiveData<String>("")
    val selectedCategory: LiveData<String> = _selectedCategory

    private val _priceRange = MutableLiveData<Pair<Double, Double>>(0.0 to 100000.0)
    val priceRange: LiveData<Pair<Double, Double>> = _priceRange

    init {
        loadFeaturedProducts()
    }

    /**
     * Load featured products on dashboard
     */
    private fun loadFeaturedProducts() {
        _homeState.value = HomeState.Loading

        viewModelScope.launch {
            productRepository.getFeaturedProducts()
                .catch { exception ->
                    Timber.e(exception, "Error loading featured products")
                    _homeState.value = HomeState.Error(
                        exception.message ?: "Failed to load products"
                    )
                }
                .collect { result ->
                    result
                        .onSuccess { products ->
                            _homeState.value = HomeState.Success(
                                featuredProducts = products,
                                latestProducts = products.shuffled()
                            )
                        }
                        .onFailure { exception ->
                            _homeState.value = HomeState.Error(
                                exception.message ?: "Failed to load products"
                            )
                        }
                }
        }
    }

    /**
     * Search products by query
     */
    fun searchProducts(query: String) {
        _searchQuery.value = query

        if (query.isEmpty()) {
            loadFeaturedProducts()
            return
        }

        _homeState.value = HomeState.Loading

        viewModelScope.launch {
            productRepository.searchProducts(query, _selectedCategory.value ?: "")
                .catch { exception ->
                    Timber.e(exception, "Error searching products")
                    _homeState.value = HomeState.Error(
                        exception.message ?: "Search failed"
                    )
                }
                .collect { result ->
                    result
                        .onSuccess { products ->
                            _homeState.value = HomeState.Success(
                                featuredProducts = products
                            )
                        }
                        .onFailure { exception ->
                            _homeState.value = HomeState.Error(
                                exception.message ?: "Search failed"
                            )
                        }
                }
        }
    }

    /**
     * Filter products by category
     */
    fun filterByCategory(category: String) {
        _selectedCategory.value = category
        _homeState.value = HomeState.Loading

        viewModelScope.launch {
            productRepository.getProductsByCategory(category)
                .catch { exception ->
                    Timber.e(exception, "Error filtering by category")
                    _homeState.value = HomeState.Error(
                        exception.message ?: "Filter failed"
                    )
                }
                .collect { result ->
                    result
                        .onSuccess { products ->
                            _homeState.value = HomeState.Success(
                                featuredProducts = products
                            )
                        }
                        .onFailure { exception ->
                            _homeState.value = HomeState.Error(
                                exception.message ?: "Filter failed"
                            )
                        }
                }
        }
    }

    /**
     * Filter products by price range
     */
    fun filterByPriceRange(minPrice: Double, maxPrice: Double) {
        _priceRange.value = minPrice to maxPrice
    }

    /**
     * Refresh featured products
     */
    fun refreshProducts() {
        loadFeaturedProducts()
    }

    /**
     * Clear all filters
     */
    fun clearFilters() {
        _selectedCategory.value = ""
        _searchQuery.value = ""
        _priceRange.value = 0.0 to 100000.0
        loadFeaturedProducts()
    }

    /**
     * Get product categories
     */
    fun getCategories(): List<String> = listOf(
        "Smartphones",
        "Laptops",
        "Computer Parts",
        "Accessories",
        "CCTV",
        "Arduino",
        "Sensors",
        "Smart Devices"
    )
}

/**
 * Product Grid ViewModel
 * Manages product listing and infinite scrolling
 */
@HiltViewModel
class ProductGridViewModel @Inject constructor(
    private val productRepository: ProductRepository
) : ViewModel() {

    private val _products = MutableLiveData<List<Product>>(emptyList())
    val products: LiveData<List<Product>> = _products

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>(null)
    val errorMessage: LiveData<String?> = _errorMessage

    private var currentPage = 0
    private var isLastPage = false

    fun loadProducts(category: String = "") {
        if (isLoading.value == true) return

        _isLoading.value = true

        viewModelScope.launch {
            val repository = if (category.isNotEmpty()) {
                productRepository.getProductsByCategory(category)
            } else {
                productRepository.getFeaturedProducts()
            }

            repository
                .catch { exception ->
                    Timber.e(exception, "Error loading products")
                    _errorMessage.value = exception.message ?: "Failed to load products"
                    _isLoading.value = false
                }
                .collect { result ->
                    result
                        .onSuccess { newProducts ->
                            _products.value = (_products.value ?: emptyList()) + newProducts
                            _isLoading.value = false
                            currentPage++
                        }
                        .onFailure { exception ->
                            _errorMessage.value = exception.message ?: "Failed to load products"
                            _isLoading.value = false
                        }
                }
        }
    }

    fun loadMoreProducts(category: String = "") {
        if (isLastPage || isLoading.value == true) return
        loadProducts(category)
    }
}

/**
 * Search ViewModel
 * Manages search suggestions and history
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val productRepository: ProductRepository
) : ViewModel() {

    private val _searchResults = MutableLiveData<List<Product>>(emptyList())
    val searchResults: LiveData<List<Product>> = _searchResults

    private val _searchSuggestions = MutableLiveData<List<String>>(emptyList())
    val searchSuggestions: LiveData<List<String>> = _searchSuggestions

    private val _searchHistory = MutableLiveData<List<String>>(emptyList())
    val searchHistory: LiveData<List<String>> = _searchHistory

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    fun performSearch(query: String) {
        if (query.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }

        _isLoading.value = true

        viewModelScope.launch {
            productRepository.searchProducts(query)
                .catch { exception ->
                    Timber.e(exception, "Search error")
                    _isLoading.value = false
                }
                .collect { result ->
                    result
                        .onSuccess { products ->
                            _searchResults.value = products
                            addToSearchHistory(query)
                        }
                        .onFailure { exception ->
                            Timber.e(exception, "Search failed")
                        }
                    _isLoading.value = false
                }
        }
    }

    fun getSuggestions(query: String) {
        val suggestions = listOf(
            "Smartphones",
            "Laptops under ₱30000",
            "Laptop Gaming",
            "Wireless Earbuds",
            "Phone Screen Protector",
            "USB Cable",
            "Phone Charger",
            "Bluetooth Speaker"
        ).filter { it.contains(query, ignoreCase = true) }

        _searchSuggestions.value = suggestions
    }

    private fun addToSearchHistory(query: String) {
        val history = (_searchHistory.value ?: emptyList()).toMutableList()
        if (history.contains(query)) {
            history.remove(query)
        }
        history.add(0, query)
        _searchHistory.value = history.take(10)
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
    }
}
