package com.sleepcompany.rfidapp;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.sleepcompany.rfidapp.adapter.ProductSearchAdapter;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.BondingProduct;
import com.sleepcompany.rfidapp.network.BondingProductsRequest;
import com.sleepcompany.rfidapp.network.BondingResponse;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class WriteTagsActivity extends BaseDrawerActivity {

    private static final String TAG = "WriteTagsActivity";

    private MaterialToolbar toolbar;
    private TextInputEditText etSearch;
    private MaterialButton btnSearch;
    private RecyclerView rvSearchResults;
    private TextView tvNoResults;
    private CircularProgressIndicator progressIndicator;

    private ProductSearchAdapter adapter;
    private final List<BondingProduct> searchResults = new ArrayList<>();

    private static final int SEARCH_DELAY = 800;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private Runnable searchRunnable;

    private static final int REQ_WRITE_DETAIL = 101;

    private boolean isLoading = false;

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_write_tags;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        initializeViews();
        setupToolbar();
        setupRecyclerView();
        setupListeners();

        performSearch();
    }

    @Override
    protected void onResume() {
        super.onResume();
        performSearch();
    }

    private void initializeViews() {
        toolbar = findViewById(R.id.toolbar);
        etSearch = findViewById(R.id.etSearch);
        btnSearch = findViewById(R.id.btnSearch);
        rvSearchResults = findViewById(R.id.rvSearchResults);
        tvNoResults = findViewById(R.id.tvNoResults);
        progressIndicator = findViewById(R.id.progressIndicator);

        rvSearchResults.setVisibility(View.VISIBLE);
        tvNoResults.setVisibility(View.GONE);
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Bonding: Write RFID Tags");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
    }

    private void setupRecyclerView() {
        adapter = new ProductSearchAdapter(searchResults, this::onProductSelected);
        rvSearchResults.setAdapter(adapter);
        rvSearchResults.setLayoutManager(new LinearLayoutManager(this));
    }

    private void setupListeners() {
        btnSearch.setOnClickListener(v -> performSearch());

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (searchRunnable != null) {
                    searchHandler.removeCallbacks(searchRunnable);
                }

                searchRunnable = () -> performSearch();
                searchHandler.postDelayed(searchRunnable, SEARCH_DELAY);
            }
        });
    }

    private void performSearch() {
        if (searchRunnable != null) {
            searchHandler.removeCallbacks(searchRunnable);
            searchRunnable = null;
        }

        String searchTerm = etSearch.getText() != null
                ? etSearch.getText().toString().trim()
                : "";

        showProgress(true);

        BondingProductsRequest request = new BondingProductsRequest();
        request.setSearch(searchTerm);
        request.setPage(1);
        request.setLimit(200);

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.getPlanProducts(request).enqueue(new Callback<BondingResponse>() {
            @Override
            public void onResponse(Call<BondingResponse> call, Response<BondingResponse> response) {
                showProgress(false);

                if (response.isSuccessful()
                        && response.body() != null
                        && response.body().isSuccess()) {

                    List<BondingProduct> fetched = response.body().getProducts();
                    applyProductsToList(fetched, searchTerm);
                    return;
                }

                Toast.makeText(
                        WriteTagsActivity.this,
                        "Failed to fetch products: " +
                                (response.body() != null
                                        ? response.body().getMessage()
                                        : "Unknown error"),
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onFailure(Call<BondingResponse> call, Throwable t) {
                showProgress(false);
                Log.e(TAG, "getPlanProducts failed.", t);

                Toast.makeText(
                        WriteTagsActivity.this,
                        "Unable to connect to server. Please check your internet connection.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void applyProductsToList(
            List<BondingProduct> fetched,
            String searchTerm
    ) {
        searchResults.clear();

        List<BondingProduct> filtered = filterBondingProducts(fetched, searchTerm);

        if (!filtered.isEmpty()) {
            searchResults.addAll(filtered);
            adapter.notifyDataSetChanged();

            rvSearchResults.setVisibility(View.VISIBLE);
            tvNoResults.setVisibility(View.GONE);

        } else {
            adapter.notifyDataSetChanged();

            rvSearchResults.setVisibility(View.GONE);
            tvNoResults.setVisibility(View.VISIBLE);
            tvNoResults.setText("No products found.");
        }
    }

    private List<BondingProduct> filterBondingProducts(
            List<BondingProduct> input,
            String searchTerm
    ) {
        List<BondingProduct> result = new ArrayList<>();

        if (input == null) return result;

        String q = searchTerm == null ? "" : searchTerm.trim().toLowerCase();

        if (q.isEmpty()) {
            result.addAll(input);
            return result;
        }

        for (BondingProduct p : input) {
            if (p == null) continue;

            String qa = safe(p.getQaCode()).toLowerCase();
            String name = safe(p.getProductName()).toLowerCase();
            String model = safe(p.getModel()).toLowerCase();
            String sku = safe(p.getSku()).toLowerCase();
            String serialNo = String.valueOf(p.getSerialNumber());

            if (qa.contains(q)
                    || name.contains(q)
                    || model.contains(q)
                    || sku.contains(q)
                    || serialNo.contains(q)) {
                result.add(p);

            }
        }

        return result;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private void onProductSelected(BondingProduct product) {
        if (isLoading) {
            Toast.makeText(this, "Refreshing, please wait...", Toast.LENGTH_SHORT).show();
            return;
        }

        if (product == null) {
            Toast.makeText(this, "Invalid product selected", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent i = new Intent(this, WriteTagDetailActivity.class);
        i.putExtra(WriteTagDetailActivity.EXTRA_PRODUCT_ID, product.getId());
        i.putExtra(WriteTagDetailActivity.EXTRA_QA_CODE, product.getQaCode());
        i.putExtra(WriteTagDetailActivity.EXTRA_PRODUCT_NAME, product.getProductName());
        i.putExtra(WriteTagDetailActivity.EXTRA_PRODUCT_MODEL, product.getModel());

        startActivityForResult(i, REQ_WRITE_DETAIL);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_WRITE_DETAIL && resultCode == RESULT_OK) {
            performSearch();
        }
    }

    private void showProgress(boolean show) {
        isLoading = show;

        if (progressIndicator != null) {
            progressIndicator.setVisibility(show ? View.VISIBLE : View.GONE);
        }

        if (btnSearch != null) {
            btnSearch.setEnabled(!show);
        }

        if (rvSearchResults != null) {
            rvSearchResults.setAlpha(show ? 0.6f : 1.0f);
            rvSearchResults.setEnabled(!show);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (searchHandler != null && searchRunnable != null) {
            searchHandler.removeCallbacks(searchRunnable);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }
}