package com.sleepcompany.rfidapp;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.databinding.DataBindingUtil;
import androidx.databinding.ViewDataBinding;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.navigation.NavigationView;
import com.sleepcompany.rfidapp.util.PrefHelper;
import com.sleepcompany.rfidapp.util.SessionManager;

import java.util.Locale;

public abstract class BaseDrawerActivity extends AppCompatActivity
        implements NavigationView.OnNavigationItemSelectedListener {

    private static final String TAG = "BaseDrawerActivity";

    protected DrawerLayout drawerLayout;
    protected NavigationView navigationView;
    protected Toolbar toolbar;
    protected ViewDataBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int layoutId = getLayoutResourceId();

        if (layoutId != 0) {
            if (useDataBinding()) {
                binding = DataBindingUtil.setContentView(this, layoutId);
            } else {
                setContentView(layoutId);
            }
        }

        drawerLayout = findViewById(R.id.drawer_layout);
        navigationView = findViewById(R.id.nav_view);
        toolbar = findViewById(R.id.toolbar);

        setupToolbarAndDrawer();
        setupNavigationDrawer();
    }

    private void setupToolbarAndDrawer() {

        if (toolbar != null) {
            setSupportActionBar(toolbar);

            if (drawerLayout != null) {
                ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
                        this,
                        drawerLayout,
                        toolbar,
                        R.string.navigation_drawer_open,
                        R.string.navigation_drawer_close
                );

                drawerLayout.addDrawerListener(toggle);
                toggle.syncState();
            }
        }

        if (navigationView != null) {
            navigationView.setNavigationItemSelectedListener(this);
        }

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(getToolbarTitle());
        }
    }

    protected void setupNavigationDrawer() {

        if (navigationView == null) {
            return;
        }

        /*
         * Permission: Write Tags
         */
        Menu menu = navigationView.getMenu();

        MenuItem writeItem = menu.findItem(R.id.nav_write_tags);

        boolean canWriteBonding =
                PrefHelper.hasPermission(this, "write.bonding");

        if (writeItem != null) {
            writeItem.setVisible(canWriteBonding);
        }

        /*
         * Permission: Reprocess
         */
        MenuItem reprocessItem = menu.findItem(R.id.nav_reprocess);

        boolean canReprocess =
                PrefHelper.hasPermission(this, "write.bonding");

        if (reprocessItem != null) {
            reprocessItem.setVisible(canReprocess);
        }

        setupDrawerHeader();
    }

    private void setupDrawerHeader() {

        if (navigationView == null) {
            return;
        }

        View header;

        if (navigationView.getHeaderCount() > 0) {
            header = navigationView.getHeaderView(0);
        } else {
            header = navigationView.inflateHeaderView(R.layout.nav_header);
        }

        if (header == null) {
            return;
        }

        TextView tvUserName = header.findViewById(R.id.tvUserName);

        String savedUserName =
                PrefHelper.getHeaderUserName(this);

        String savedWorkingStage =
                PrefHelper.getHeaderWorkingStage(this);

        String formattedStage =
                formatWorkingStage(savedWorkingStage);

        String finalText;

        if (savedUserName == null
                || savedUserName.trim().isEmpty()) {

            finalText = formattedStage;

        } else {

            finalText =
                    savedUserName.trim()
                            + " ("
                            + formattedStage
                            + ")";
        }

        if (tvUserName != null) {
            tvUserName.setText(finalText);
        }

        Log.d(TAG, "Drawer header updated.");
    }

    private String formatWorkingStage(String workingStage) {

        if (workingStage == null
                || workingStage.trim().isEmpty()) {

            return "-";
        }

        String stage = workingStage
                .trim()
                .replace('_', ' ')
                .toLowerCase(Locale.getDefault());

        StringBuilder formatted =
                new StringBuilder(stage.length());

        boolean capitalizeNext = true;

        for (char character : stage.toCharArray()) {

            if (capitalizeNext
                    && Character.isLetter(character)) {

                formatted.append(
                        Character.toUpperCase(character)
                );

                capitalizeNext = false;

            } else {

                formatted.append(character);
            }

            if (Character.isWhitespace(character)) {
                capitalizeNext = true;
            }
        }

        return formatted.toString();
    }

    @LayoutRes
    protected abstract int getLayoutResourceId();

    protected boolean useDataBinding() {
        return false;
    }

    protected String getToolbarTitle() {
        return "Dashboard";
    }

    /**
     * Navigate to another activity from the navigation drawer.
     *
     * Online-only version:
     * no offline state is passed between activities.
     */
    protected void navigateTo(Class<?> activityClass) {

        if (!activityClass.isInstance(this)) {

            Intent intent =
                    new Intent(this, activityClass);

            intent.addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
            );

            startActivity(intent);

            overridePendingTransition(
                    android.R.anim.fade_in,
                    android.R.anim.fade_out
            );
        }
    }

    @Override
    public boolean onNavigationItemSelected(
            @NonNull MenuItem item) {

        if (handleNavigationItem(item)) {

            closeNavigationDrawer();

            return true;
        }

        int id = item.getItemId();

        if (id == R.id.nav_dashboard) {

            navigateTo(DashboardActivity.class);

        } else if (id == R.id.nav_products) {

            navigateTo(ProductsActivity.class);

        } else if (id == R.id.nav_rfid_scan) {

            navigateTo(ScannerActivity.class);

        } else if (id == R.id.nav_write_tags) {

            navigateTo(WriteTagsActivity.class);

        } else if (id == R.id.nav_reprocess) {

            navigateTo(ReprocessActivity.class);

        } else if (id == R.id.nav_settings) {

            navigateTo(SettingsActivity.class);

        } else if (id == R.id.nav_logout) {

            SessionManager.logoutKeepPreferences(this);

            Intent intent =
                    new Intent(this, LoginActivity.class);

            intent.setFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
            );

            startActivity(intent);
            finish();
        }

        closeNavigationDrawer();

        return true;
    }

    private void closeNavigationDrawer() {

        if (drawerLayout != null) {

            drawerLayout.closeDrawer(
                    GravityCompat.START
            );
        }
    }

    protected boolean handleNavigationItem(
            @NonNull MenuItem item) {

        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();

        setupNavigationDrawer();
    }

    private long backPressedTime = 0;

    @Override
    public void onBackPressed() {

        if (drawerLayout != null
                && drawerLayout.isDrawerOpen(
                GravityCompat.START)) {

            drawerLayout.closeDrawer(
                    GravityCompat.START
            );

            return;
        }

        if (System.currentTimeMillis()
                - backPressedTime < 2000) {

            super.onBackPressed();

        } else {

            backPressedTime =
                    System.currentTimeMillis();

            Toast.makeText(
                    this,
                    "Press back again to exit",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }
}