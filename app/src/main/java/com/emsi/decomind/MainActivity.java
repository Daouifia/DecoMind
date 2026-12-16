/*
 * Projet : DecoMind
 * Fichier : MainActivity.java
 * Description : Écran d'accueil : liste des projets (SQLite + SimpleCursorAdapter), tri, suppression
 * Responsable(s) :
 * - Aouifia Doha
 */

package com.emsi.decomind;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.SimpleCursorAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.emsi.decomind.data.DataStore;
import com.emsi.decomind.data.DatabaseHelper;

public class MainActivity extends DecoActivity {

    private static final String STATE_TRI = "tri";

    private DatabaseHelper databaseHelper;
    private SimpleCursorAdapter adapter;
    private int tri = DatabaseHelper.TRI_RECENT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (savedInstanceState != null) {
            tri = savedInstanceState.getInt(STATE_TRI, DatabaseHelper.TRI_RECENT);
        }

        // Ouverture de la base de données SQLite
        databaseHelper = new DatabaseHelper(this);

        ListView listProjects = findViewById(R.id.list_projects);
        Button btnNew = findViewById(R.id.btn_new_project);
        Button btnSort = findViewById(R.id.btn_sort);

        // SimpleCursorAdapter : colonnes du Cursor (from) -> vues de la ligne (to)
        String[] from = {"nom", "nb_pieces"};
        int[] to = {android.R.id.text1, android.R.id.text2};
        adapter = new SimpleCursorAdapter(this, android.R.layout.simple_list_item_2,
                databaseHelper.afficherProjets(tri), from, to, 0);
        // Deuxième ligne : "N pièce(s) - budget : X DH" (texte défini dans strings.xml)
        adapter.setViewBinder((view, cursor, columnIndex) -> {
            if (view.getId() == android.R.id.text2) {
                int nbPieces = cursor.getInt(cursor.getColumnIndexOrThrow("nb_pieces"));
                double budget = cursor.getDouble(cursor.getColumnIndexOrThrow("budget"));
                ((TextView) view).setText(getString(R.string.project_line,
                        nbPieces, DataStore.formatMoney(budget)));
                return true;
            }
            return false;
        });
        listProjects.setAdapter(adapter);
        listProjects.setEmptyView(findViewById(R.id.empty_view));

        // Sélection d'un projet : ouverture de sa fiche (identifiant + nom transmis)
        listProjects.setOnItemClickListener((parent, view, position, id) -> {
            Cursor c = (Cursor) parent.getItemAtPosition(position);
            Intent intent = new Intent(MainActivity.this, ProjectDetailActivity.class);
            intent.putExtra("project_id", (int) id);
            intent.putExtra("project_name", c.getString(c.getColumnIndexOrThrow("nom")));
            startActivity(intent);
        });

        // Appui long : suppression après confirmation
        listProjects.setOnItemLongClickListener((parent, view, position, id) -> {
            Cursor c = (Cursor) parent.getItemAtPosition(position);
            confirmDelete(id, c.getString(c.getColumnIndexOrThrow("nom")));
            return true;
        });

        btnNew.setOnClickListener(v -> openNewProject());
        btnSort.setOnClickListener(this::showSortMenu);
    }

    @Override
    protected void onResume() {
        super.onResume();
        actualiserListe();
    }

    // Après un ajout / une modification / une suppression : nouveau SELECT puis changeCursor()
    private void actualiserListe() {
        adapter.changeCursor(databaseHelper.afficherProjets(tri));
    }

    private void openNewProject() {
        Intent intent = new Intent(this, ProjectFormActivity.class);
        intent.putExtra("mode", "create");
        startActivity(intent);
    }

    private void showSortMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_sort, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.sort_recent) {
                tri = DatabaseHelper.TRI_RECENT;
            } else if (id == R.id.sort_name) {
                tri = DatabaseHelper.TRI_NOM;
            } else if (id == R.id.sort_budget) {
                tri = DatabaseHelper.TRI_BUDGET;
            }
            actualiserListe();
            return true;
        });
        popup.show();
    }

    private void confirmDelete(long projectId, String projectName) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_project_title)
                .setMessage(getString(R.string.delete_project_message, projectName))
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    databaseHelper.supprimerProjet(projectId);
                    actualiserListe();
                    Toast.makeText(this, R.string.project_deleted, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_new_project) {
            openNewProject();
            return true;
        } else if (id == R.id.action_refresh) {
            actualiserListe();
            Toast.makeText(this, R.string.list_refreshed, Toast.LENGTH_SHORT).show();
            return true;
        } else if (id == R.id.action_about) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.about_title)
                    .setMessage(R.string.about_message)
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TRI, tri);
    }

    // Libération des ressources : Cursor puis base de données
    @Override
    protected void onDestroy() {
        if (adapter != null) {
            adapter.changeCursor(null);
        }
        if (databaseHelper != null) {
            databaseHelper.close();
        }
        super.onDestroy();
    }
}