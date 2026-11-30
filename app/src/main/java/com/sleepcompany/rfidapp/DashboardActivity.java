package com.sleepcompany.rfidapp;

import android.os.Bundle;
import android.util.Log;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.GravityCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textview.MaterialTextView;
import com.sleepcompany.rfidapp.model.DashboardResponse;
import com.sleepcompany.rfidapp.model.Kpis;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.util.PrefHelper;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class DashboardActivity extends BaseDrawerActivity {

    private static final String TAG = "DashboardActivity";

    /*
     * =========================================================
     * DASHBOARD VIEWS
     * =========================================================
     */

    private MaterialTextView tvPackagingToday;
    private MaterialTextView tvZipCoverToday;
    private MaterialTextView tvTapeEdgeToday;
    private MaterialTextView tvBondingToday;

    private MaterialButton btnRefreshDashboard;
    private MaterialButton btnScanRFID;
    private MaterialButton btnViewProducts;
    private MaterialButton btnWriteTag;

    /*
     * =========================================================
     * API STATE
     * =========================================================
     */

    private Call<DashboardResponse> currentSummaryCall;

    private boolean activityDestroyed = false;


    /*
     * =========================================================
     * LAYOUT
     * =========================================================
     */

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_dashboard;
    }


    /*
     * =========================================================
     * ACTIVITY
     * =========================================================
     */

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        initializeViews();

        setupRefreshButton();
        setupQuickActions();

        setDefaultKpis();

        /*
         * Load dashboard only once when screen opens.
         *
         * There is NO automatic polling.
         *
         * Further refresh happens only when user taps
         * the Refresh button.
         */
        loadDashboardFromApi();
    }


    /*
     * =========================================================
     * INITIALIZE VIEWS
     * =========================================================
     */

    private void initializeViews() {

        tvPackagingToday =
                findViewById(R.id.tvPackagingToday);

        tvZipCoverToday =
                findViewById(R.id.tvZipCoverToday);

        tvTapeEdgeToday =
                findViewById(R.id.tvTapeEdgeToday);

        tvBondingToday =
                findViewById(R.id.tvBondingToday);


        btnRefreshDashboard =
                findViewById(R.id.btnRefreshDashboard);

        btnScanRFID =
                findViewById(R.id.btnScanRFID);

        btnViewProducts =
                findViewById(R.id.btnViewProducts);

        btnWriteTag =
                findViewById(R.id.btnWriteTag);
    }


    /*
     * =========================================================
     * REFRESH BUTTON
     * =========================================================
     */

    private void setupRefreshButton() {

        btnRefreshDashboard.setOnClickListener(view -> {

            /*
             * Prevent duplicate API calls when user taps
             * Refresh multiple times quickly.
             */
            if (currentSummaryCall != null) {
                return;
            }

            loadDashboardFromApi();
        });
    }


    /*
     * =========================================================
     * QUICK ACTIONS
     * =========================================================
     */

    private void setupQuickActions() {

        btnScanRFID.setOnClickListener(view ->
                navigateTo(ScannerActivity.class)
        );

        btnViewProducts.setOnClickListener(view ->
                navigateTo(ProductsActivity.class)
        );

        btnWriteTag.setOnClickListener(view -> {

            boolean canWrite = PrefHelper.hasPermission(
                    DashboardActivity.this,
                    "write.bonding"
            );

            if (!canWrite) {

                showMessage(
                        "You don't have permission to write tags"
                );

                return;
            }

            navigateTo(WriteTagsActivity.class);
        });

        refreshWritePermission();
    }


    /*
     * =========================================================
     * WRITE TAG PERMISSION
     * =========================================================
     */

    private void refreshWritePermission() {

        if (btnWriteTag == null) {
            return;
        }

        boolean canWrite = PrefHelper.hasPermission(
                this,
                "write.bonding"
        );

        btnWriteTag.setEnabled(canWrite);

        btnWriteTag.setAlpha(
                canWrite ? 1f : 0.56f
        );
    }


    /*
     * =========================================================
     * DEFAULT KPI VALUES
     * =========================================================
     */

    private void setDefaultKpis() {

        if (!canUpdateUi()) {
            return;
        }

        tvPackagingToday.setText("0");
        tvZipCoverToday.setText("0");
        tvTapeEdgeToday.setText("0");
        tvBondingToday.setText("0");
    }


    /*
     * =========================================================
     * UPDATE DASHBOARD
     * =========================================================
     */

    private void updateKpis(Kpis kpis) {

        if (!canUpdateUi()) {
            return;
        }

        if (kpis == null) {

            setDefaultKpis();

            return;
        }


        tvPackagingToday.setText(
                String.valueOf(
                        kpis.packaging_today != null
                                ? kpis.packaging_today
                                : 0
                )
        );


        tvZipCoverToday.setText(
                String.valueOf(
                        kpis.zip_cover_today != null
                                ? kpis.zip_cover_today
                                : 0
                )
        );


        tvTapeEdgeToday.setText(
                String.valueOf(
                        kpis.tape_edge_today != null
                                ? kpis.tape_edge_today
                                : 0
                )
        );


        tvBondingToday.setText(
                String.valueOf(
                        kpis.bonding_today != null
                                ? kpis.bonding_today
                                : 0
                )
        );
    }


    /*
     * =========================================================
     * DASHBOARD API
     * =========================================================
     */

    private void loadDashboardFromApi() {

        if (activityDestroyed) {
            return;
        }

        /*
         * Do not allow multiple dashboard requests
         * at the same time.
         */
        if (currentSummaryCall != null) {
            return;
        }

        setRefreshLoading(true);


        ApiService apiService =
                ApiClient
                        .getClient(getApplicationContext())
                        .create(ApiService.class);


        currentSummaryCall =
                apiService.getDashboardSummary();


        currentSummaryCall.enqueue(
                new Callback<DashboardResponse>() {

                    @Override
                    public void onResponse(
                            @NonNull Call<DashboardResponse> call,
                            @NonNull Response<DashboardResponse> response
                    ) {

                        /*
                         * Ignore response from an old/cancelled call.
                         */
                        if (call != currentSummaryCall) {
                            return;
                        }

                        currentSummaryCall = null;

                        setRefreshLoading(false);


                        if (!canUpdateUi()) {
                            return;
                        }


                        DashboardResponse body =
                                response.body();


                        if (response.isSuccessful()
                                && body != null
                                && Boolean.TRUE.equals(body.success)
                                && body.data != null
                                && body.data.kpis != null) {

                            updateKpis(
                                    body.data.kpis
                            );


                            Log.d(
                                    TAG,
                                    "Dashboard loaded successfully"
                            );

                            return;
                        }


                        /*
                         * API responded, but response structure
                         * or HTTP status was not valid.
                         */
                        int statusCode =
                                response.code();


                        Log.e(
                                TAG,
                                "Dashboard request failed. HTTP "
                                        + statusCode
                        );


                        if (statusCode == 401) {

                            showMessage(
                                    "Session expired. Please login again."
                            );

                        } else if (body != null
                                && body.message != null
                                && !body.message.trim().isEmpty()) {

                            showMessage(
                                    body.message.trim()
                            );

                        } else {

                            showMessage(
                                    "Unable to load dashboard."
                            );
                        }
                    }


                    @Override
                    public void onFailure(
                            @NonNull Call<DashboardResponse> call,
                            @NonNull Throwable throwable
                    ) {

                        /*
                         * Ignore callbacks belonging to old requests.
                         */
                        if (call != currentSummaryCall) {
                            return;
                        }


                        currentSummaryCall = null;


                        if (call.isCanceled()
                                || activityDestroyed) {

                            return;
                        }


                        setRefreshLoading(false);


                        Log.e(
                                TAG,
                                "Dashboard API request failed",
                                throwable
                        );


                        showMessage(
                                "Unable to refresh dashboard. Check internet/server connection."
                        );
                    }
                }
        );
    }


    /*
     * =========================================================
     * REFRESH BUTTON LOADING STATE
     * =========================================================
     */

    private void setRefreshLoading(boolean loading) {

        if (!canUpdateUi()
                || btnRefreshDashboard == null) {

            return;
        }


        btnRefreshDashboard.setEnabled(
                !loading
        );


        btnRefreshDashboard.setText(
                loading
                        ? "Refreshing..."
                        : "Refresh"
        );
    }


    /*
     * =========================================================
     * MESSAGE
     * =========================================================
     */

    private void showMessage(String message) {

        if (!canUpdateUi()
                || message == null
                || message.trim().isEmpty()) {

            return;
        }


        Snackbar.make(
                findViewById(R.id.drawer_layout),
                message,
                Snackbar.LENGTH_SHORT
        ).show();
    }


    /*
     * =========================================================
     * UI STATE
     * =========================================================
     */

    private boolean canUpdateUi() {

        return !activityDestroyed
                && !isFinishing()
                && !isDestroyed();
    }


    /*
     * =========================================================
     * LIFECYCLE
     * =========================================================
     */

    @Override
    protected void onResume() {
        super.onResume();

        /*
         * Refresh permission only.
         *
         * DO NOT call dashboard API here.
         */
        refreshWritePermission();
    }


    @Override
    protected void onStop() {

        /*
         * Dashboard is no longer visible.
         *
         * Cancel any request currently running.
         */
        if (currentSummaryCall != null) {

            currentSummaryCall.cancel();
            currentSummaryCall = null;
        }

        super.onStop();
    }


    @Override
    protected void onDestroy() {

        activityDestroyed = true;


        if (currentSummaryCall != null) {

            currentSummaryCall.cancel();
            currentSummaryCall = null;
        }


        super.onDestroy();
    }


    /*
     * =========================================================
     * DRAWER
     * =========================================================
     */

    @Override
    public boolean onNavigationItemSelected(
            @NonNull MenuItem item
    ) {

        if (item.getItemId()
                == R.id.nav_dashboard) {

            if (drawerLayout != null) {

                drawerLayout.closeDrawer(
                        GravityCompat.START
                );
            }

            return true;
        }


        return super.onNavigationItemSelected(item);
    }
}