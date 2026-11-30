package com.sleepcompany.rfidapp;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.sleepcompany.rfidapp.model.Product;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ProductsRequest;
import com.sleepcompany.rfidapp.network.ProductsResponse;
import com.sleepcompany.rfidapp.repository.DataRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ProductsActivity extends BaseDrawerActivity {

    private static final String TAG = "ProductsActivity";
    private static final int PAGE_SIZE = 20;
    private static final long SEARCH_DELAY_MS = 800L;

    private RecyclerView recyclerView;
    private ProductAdapter adapter;
    private MaterialButton refreshButton;
    private ExtendedFloatingActionButton scanTagButton;
    private SwipeRefreshLayout swipeRefreshLayout;
    private TextInputEditText searchInput;
    private TextView tvActiveProducts;
    private TextView tvPassedProducts;
    private TextView tvNoResults;

    private final List<Product> products = new ArrayList<>();
    private final Handler searchHandler = new Handler(Looper.getMainLooper());

    private DataRepository repository;
    private Runnable searchRunnable;

    private int currentPage = 1;
    private boolean isLoading = false;
    private boolean hasMoreData = true;
    private boolean pendingRefresh = false;
    private boolean activityDestroyed = false;
    private String currentSearchQuery = "";

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_products;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String token = ApiClient.getToken(this);
        if (token == null || token.trim().isEmpty()) {
            redirectToLogin();
            return;
        }

        repository = DataRepository.getInstance(getApplicationContext());

        setupToolbar();
        initializeViews();
        setupRecyclerView();
        setupClickListeners();
        setupSearchFunctionality();

        loadProducts(true);
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setupToolbar() {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Production Tracking");
        }
    }

    private void initializeViews() {
        recyclerView = findViewById(R.id.productsRecyclerView);
        refreshButton = findViewById(R.id.refreshProducts);
        scanTagButton = findViewById(R.id.scaneTag);
        swipeRefreshLayout = findViewById(R.id.swipeRefresh);
        searchInput = findViewById(R.id.searchInput);
        tvActiveProducts = findViewById(R.id.tvActiveProducts);
        tvPassedProducts = findViewById(R.id.tvPassedProducts);
        tvNoResults = findViewById(R.id.tvNoResults);

        swipeRefreshLayout.setColorSchemeResources(
                android.R.color.holo_blue_bright,
                android.R.color.holo_green_light,
                android.R.color.holo_orange_light
        );
    }

    private void setupRecyclerView() {
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setHasFixedSize(true);

        adapter = new ProductAdapter(products, null);
        recyclerView.setAdapter(adapter);

        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(
                    @NonNull RecyclerView recyclerView,
                    int dx,
                    int dy
            ) {
                if (dy <= 0
                        || isLoading
                        || !hasMoreData) {
                    return;
                }

                RecyclerView.LayoutManager manager = recyclerView.getLayoutManager();
                if (!(manager instanceof LinearLayoutManager)) {
                    return;
                }

                LinearLayoutManager linearManager = (LinearLayoutManager) manager;
                int visibleItems = linearManager.getChildCount();
                int totalItems = linearManager.getItemCount();
                int firstVisibleItem = linearManager.findFirstVisibleItemPosition();

                if (firstVisibleItem + visibleItems >= totalItems - 3) {
                    loadProducts(false);
                }
            }
        });
    }

    private void setupClickListeners() {
        refreshButton.setOnClickListener(view -> refreshData());

        scanTagButton.setOnClickListener(view ->
                startActivity(new Intent(this, ScannerActivity.class)));

        swipeRefreshLayout.setOnRefreshListener(this::refreshData);
    }

    private void setupSearchFunctionality() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence text,
                    int start,
                    int count,
                    int after
            ) {
                // No action required.
            }

            @Override
            public void onTextChanged(
                    CharSequence text,
                    int start,
                    int before,
                    int count
            ) {
                if (searchRunnable != null) {
                    searchHandler.removeCallbacks(searchRunnable);
                }

                String newQuery = text == null ? "" : text.toString().trim();
                searchRunnable = () -> {
                    if (newQuery.equals(currentSearchQuery)) {
                        return;
                    }

                    currentSearchQuery = newQuery;
                    refreshData();
                };

                searchHandler.postDelayed(searchRunnable, SEARCH_DELAY_MS);
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // No action required.
            }
        });
    }

    private void refreshData() {
        loadProducts(true);
    }

    private void loadProducts(boolean refresh) {
        if (repository == null || activityDestroyed) {
            return;
        }

        // Only one repository request is allowed at a time. If the user changes
        // search text or pulls to refresh during a request, run the newest
        // refresh immediately after the current request completes.
        if (isLoading) {
            if (refresh) {
                pendingRefresh = true;
                swipeRefreshLayout.setRefreshing(true);
            }
            return;
        }

        isLoading = true;

        if (refresh) {
            currentPage = 1;
            hasMoreData = true;
            swipeRefreshLayout.setRefreshing(true);
        }

        refreshButton.setEnabled(false);
        refreshButton.setText("Loading...");

        int requestedPage = currentPage;
        String requestedSearch = currentSearchQuery;

        ProductsRequest request = new ProductsRequest();
        request.setSearch(requestedSearch);
        request.setStatus("all");
        request.setPage(requestedPage);
        request.setLimit(PAGE_SIZE);

        repository.fetchProducts(
                request,
                new DataRepository.ProductsCallback() {
                    @Override
                    public void onSuccess(ProductsResponse productsResponse) {
                        handleProductsLoaded(
                                productsResponse,
                                refresh,
                                requestedPage,
                                requestedSearch
                        );
                    }

                    @Override
                    public void onSuccess(
                            ProductsResponse productsResponse,
                            boolean ignoredLegacyFlag
                    ) {
                        handleProductsLoaded(
                                productsResponse,
                                refresh,
                                requestedPage,
                                requestedSearch
                        );
                    }

                    @Override
                    public void onError(String message) {
                        if (!canUpdateUi()) {
                            return;
                        }

                        boolean newerRefreshWaiting = pendingRefresh;
                        completeLoading();

                        if (newerRefreshWaiting) {
                            return;
                        }

                        if (products.isEmpty()) {
                            showEmptyState(
                                    message != null && !message.trim().isEmpty()
                                            ? message
                                            : "Unable to load products"
                            );
                        }

                        showMessage(
                                message != null && !message.trim().isEmpty()
                                        ? message
                                        : "Unable to load products"
                        );
                    }
                }
        );
    }

    private void handleProductsLoaded(
            ProductsResponse response,
            boolean refresh,
            int requestedPage,
            String requestedSearch
    ) {
        if (!canUpdateUi()) {
            return;
        }

        // A newer search was requested while this call was running. Do not
        // briefly display the old result; complete it and start the pending one.
        if (pendingRefresh && !requestedSearch.equals(currentSearchQuery)) {
            completeLoading();
            return;
        }

        List<Product> incomingProducts = response != null
                && response.getProducts() != null
                ? response.getProducts()
                : Collections.emptyList();

        if (refresh) {
            products.clear();
        }

        if (!incomingProducts.isEmpty()) {
            products.addAll(incomingProducts);
        }

        adapter.updateProducts(products);

        ProductsResponse.Pagination pagination = response != null
                ? response.getPagination()
                : null;

        currentPage = requestedPage + 1;
        hasMoreData = pagination != null
                ? pagination.hasMorePages()
                : incomingProducts.size() >= PAGE_SIZE;

        updateStats(products, pagination);

        if (products.isEmpty()) {
            showEmptyState("No products found");
        } else {
            tvNoResults.setVisibility(View.GONE);
        }

        completeLoading();
    }

    private void completeLoading() {
        isLoading = false;

        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setRefreshing(false);
        }

        if (refreshButton != null) {
            refreshButton.setEnabled(true);
            refreshButton.setText("Refresh");
        }

        if (pendingRefresh && !activityDestroyed) {
            pendingRefresh = false;
            loadProducts(true);
        }
    }

    private void showEmptyState(String message) {
        tvNoResults.setVisibility(View.VISIBLE);
        tvNoResults.setText(message);
        updateStats(Collections.emptyList(), null);
    }

    private void updateStats(
            List<Product> productList,
            ProductsResponse.Pagination pagination
    ) {
        List<Product> safeProducts = productList != null
                ? productList
                : Collections.emptyList();

        int total = pagination != null
                ? pagination.getTotal()
                : safeProducts.size();
        tvActiveProducts.setText(String.valueOf(total));

        int passed = 0;
        for (Product product : safeProducts) {
            if (product != null
                    && ("PASS".equalsIgnoreCase(product.getQcStatus())
                    || "PASS".equalsIgnoreCase(product.getLatestStatus()))) {
                passed++;
            }
        }

        tvPassedProducts.setText(String.valueOf(passed));
    }

    private boolean canUpdateUi() {
        return !activityDestroyed && !isFinishing() && !isDestroyed();
    }

    private void showMessage(String message) {
        if (recyclerView == null || message == null || message.trim().isEmpty()) {
            return;
        }

        Snackbar.make(recyclerView, message, Snackbar.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        pendingRefresh = false;

        if (searchRunnable != null) {
            searchHandler.removeCallbacks(searchRunnable);
        }
        searchHandler.removeCallbacksAndMessages(null);

        super.onDestroy();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }
}