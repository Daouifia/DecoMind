package com.emsi.decomind.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.emsi.decomind.R;
import com.emsi.decomind.model.ColorOption;
import com.emsi.decomind.model.Furniture;
import com.emsi.decomind.model.Project;
import com.emsi.decomind.model.Room;
import com.emsi.decomind.model.SelectedItem;

public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "decomind.db";
    private static final int DB_VERSION = 1;

    // Modes de tri de la liste des projets
    public static final int TRI_RECENT = 0;
    public static final int TRI_NOM = 1;
    public static final int TRI_BUDGET = 2;

    private final Context appContext;

    public DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
        appContext = context.getApplicationContext();
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    // Appelée une seule fois : à la première ouverture de la base
    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE projet (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "nom TEXT NOT NULL, " +
                "description TEXT, " +
                "budget REAL NOT NULL DEFAULT 0, " +
                "rappel TEXT)");

        db.execSQL("CREATE TABLE piece (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "projet_id INTEGER NOT NULL, " +
                "type TEXT NOT NULL, " +
                "nom TEXT NOT NULL, " +
                "longueur REAL NOT NULL, " +
                "largeur REAL NOT NULL, " +
                "hauteur REAL NOT NULL, " +
                "photo_uri TEXT, " +
                "style TEXT, " +
                "couleurs TEXT, " +
                "FOREIGN KEY (projet_id) REFERENCES projet(id))");

        db.execSQL("CREATE TABLE piece_meuble (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "piece_id INTEGER NOT NULL, " +
                "meuble_id INTEGER NOT NULL, " +
                "quantite INTEGER NOT NULL, " +
                "FOREIGN KEY (piece_id) REFERENCES piece(id))");

        insererDonneesExemple(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 : aucune migration nécessaire.
    }

    // ------------------------------------------------------------------
    // PROJETS
    // ------------------------------------------------------------------

    public long ajouterProjet(String nom, String description, double budget) {
        return insererProjet(getWritableDatabase(), nom, description, budget);
    }

    // Liste des projets pour le SimpleCursorAdapter (la colonne id est renommée _id)
    public Cursor afficherProjets(int tri) {
        String ordre;
        if (tri == TRI_NOM) {
            ordre = "nom COLLATE NOCASE ASC";
        } else if (tri == TRI_BUDGET) {
            ordre = "budget ASC";
        } else {
            ordre = "id DESC";
        }
        SQLiteDatabase db = getReadableDatabase();
        return db.rawQuery("SELECT id AS _id, nom, description, budget, rappel, " +
                "(SELECT COUNT(*) FROM piece WHERE piece.projet_id = projet.id) AS nb_pieces " +
                "FROM projet ORDER BY " + ordre, null);
    }

    // Retourne le projet complet (pièces, couleurs, meubles) ou null s'il n'existe pas
    public Project getProjet(long id) {
        DataStore.init(appContext);
        SQLiteDatabase db = getReadableDatabase();
        Project project = null;
        Cursor c = db.rawQuery("SELECT id, nom, description, budget, rappel FROM projet WHERE id = ?",
                new String[]{String.valueOf(id)});
        if (c.moveToFirst()) {
            project = new Project((int) c.getLong(c.getColumnIndexOrThrow("id")),
                    texte(c, "nom"), texte(c, "description"),
                    c.getDouble(c.getColumnIndexOrThrow("budget")));
            project.setReminder(texte(c, "rappel"));
        }
        c.close();
        if (project != null) {
            chargerPieces(db, project);
        }
        return project;
    }

    public int modifierProjet(long id, String nom, String description) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("nom", nom);
        values.put("description", description);
        return db.update("projet", values, "id = ?", new String[]{String.valueOf(id)});
    }

    public int modifierBudget(long id, double budget) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("budget", budget);
        return db.update("projet", values, "id = ?", new String[]{String.valueOf(id)});
    }

    public int modifierRappel(long id, String rappel) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("rappel", rappel);
        return db.update("projet", values, "id = ?", new String[]{String.valueOf(id)});
    }

    public Cursor afficherRappels() {
        return getReadableDatabase().rawQuery(
                "SELECT id, nom, rappel FROM projet WHERE rappel IS NOT NULL AND rappel != ''", null);
    }

    public Cursor lireRappel(int id) {
        return getReadableDatabase().rawQuery("SELECT nom, rappel FROM projet WHERE id = ?",
                new String[]{String.valueOf(id)});
    }

    // Supprime le projet, ses pièces et leurs meubles (dans une seule transaction)
    public int supprimerProjet(long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] args = new String[]{String.valueOf(id)};
        int resultat;
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM piece_meuble WHERE piece_id IN " +
                    "(SELECT id FROM piece WHERE projet_id = ?)", args);
            db.delete("piece", "projet_id = ?", args);
            resultat = db.delete("projet", "id = ?", args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (resultat > 0) com.emsi.decomind.ReminderReceiver.cancel(appContext, (int) id);
        return resultat;
    }

    // ------------------------------------------------------------------
    // PIECES
    // ------------------------------------------------------------------

    public long ajouterPiece(long projetId, Room room) {
        return insererPiece(getWritableDatabase(), projetId, room.getType(), room.getName(),
                room.getLength(), room.getWidth(), room.getHeight(),
                room.getPhotoUri(), room.getStyle(), joindreCouleurs(room));
    }

    // Liste des pièces d'un projet pour le SimpleCursorAdapter
    public Cursor afficherPieces(long projetId) {
        SQLiteDatabase db = getReadableDatabase();
        return db.rawQuery("SELECT id AS _id, nom, type, longueur, largeur " +
                        "FROM piece WHERE projet_id = ? ORDER BY id",
                new String[]{String.valueOf(projetId)});
    }

    public int modifierPiece(Room room) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("type", room.getType());
        values.put("nom", room.getName());
        values.put("longueur", room.getLength());
        values.put("largeur", room.getWidth());
        values.put("hauteur", room.getHeight());
        values.put("photo_uri", room.getPhotoUri());
        return db.update("piece", values, "id = ?", new String[]{String.valueOf(room.getId())});
    }

    // Enregistre le style et les couleurs choisis pour une pièce
    public int modifierDecoration(Room room) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("style", room.getStyle());
        values.put("couleurs", joindreCouleurs(room));
        return db.update("piece", values, "id = ?", new String[]{String.valueOf(room.getId())});
    }

    public int supprimerPiece(long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] args = new String[]{String.valueOf(id)};
        int resultat;
        db.beginTransaction();
        try {
            db.delete("piece_meuble", "piece_id = ?", args);
            resultat = db.delete("piece", "id = ?", args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return resultat;
    }

    // ------------------------------------------------------------------
    // MEUBLES D'UNE PIECE
    // ------------------------------------------------------------------

    // Remplace les meubles enregistrés d'une pièce par ceux de l'objet Room
    public void enregistrerMeubles(Room room) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("piece_meuble", "piece_id = ?", new String[]{String.valueOf(room.getId())});
            for (SelectedItem item : room.getItems()) {
                insererMeuble(db, room.getId(), item.getFurniture().getId(), item.getQuantity());
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ------------------------------------------------------------------
    // Méthodes internes
    // ------------------------------------------------------------------

    private long insererProjet(SQLiteDatabase db, String nom, String description, double budget) {
        ContentValues values = new ContentValues();
        values.put("nom", nom);
        values.put("description", description);
        values.put("budget", budget);
        values.put("rappel", "");
        return db.insert("projet", null, values);
    }

    private long insererPiece(SQLiteDatabase db, long projetId, String type, String nom,
                              double longueur, double largeur, double hauteur,
                              String photoUri, String style, String couleurs) {
        ContentValues values = new ContentValues();
        values.put("projet_id", projetId);
        values.put("type", type);
        values.put("nom", nom);
        values.put("longueur", longueur);
        values.put("largeur", largeur);
        values.put("hauteur", hauteur);
        values.put("photo_uri", photoUri);
        values.put("style", style);
        values.put("couleurs", couleurs);
        return db.insert("piece", null, values);
    }

    private long insererMeuble(SQLiteDatabase db, long pieceId, int meubleId, int quantite) {
        ContentValues values = new ContentValues();
        values.put("piece_id", pieceId);
        values.put("meuble_id", meubleId);
        values.put("quantite", quantite);
        return db.insert("piece_meuble", null, values);
    }

    // Charge les pièces (avec couleurs et meubles) d'un projet
    private void chargerPieces(SQLiteDatabase db, Project project) {
        Cursor c = db.rawQuery("SELECT id, type, nom, longueur, largeur, hauteur, " +
                        "photo_uri, style, couleurs FROM piece WHERE projet_id = ? ORDER BY id",
                new String[]{String.valueOf(project.getId())});
        while (c.moveToNext()) {
            Room room = new Room((int) c.getLong(c.getColumnIndexOrThrow("id")),
                    texte(c, "type"), texte(c, "nom"),
                    c.getDouble(c.getColumnIndexOrThrow("longueur")),
                    c.getDouble(c.getColumnIndexOrThrow("largeur")),
                    c.getDouble(c.getColumnIndexOrThrow("hauteur")));
            room.setPhotoUri(texte(c, "photo_uri"));
            room.setStyle(texte(c, "style"));
            String couleurs = texte(c, "couleurs");
            if (!couleurs.isEmpty()) {
                for (String nom : couleurs.split("\\|")) {
                    ColorOption color = DataStore.findColor(nom);
                    if (color != null) {
                        room.getColors().add(color);
                    }
                }
            }
            chargerMeubles(db, room);
            project.getRooms().add(room);
        }
        c.close();
    }

    private void chargerMeubles(SQLiteDatabase db, Room room) {
        Cursor c = db.rawQuery("SELECT meuble_id, quantite FROM piece_meuble " +
                        "WHERE piece_id = ? ORDER BY id",
                new String[]{String.valueOf(room.getId())});
        while (c.moveToNext()) {
            Furniture furniture = DataStore.getFurniture(
                    c.getInt(c.getColumnIndexOrThrow("meuble_id")));
            if (furniture != null) {
                room.getItems().add(new SelectedItem(furniture,
                        c.getInt(c.getColumnIndexOrThrow("quantite"))));
            }
        }
        c.close();
    }

    private String joindreCouleurs(Room room) {
        StringBuilder sb = new StringBuilder();
        for (ColorOption color : room.getColors()) {
            if (sb.length() > 0) {
                sb.append("|");
            }
            sb.append(color.getName());
        }
        return sb.toString();
    }

    // Lit une colonne texte ; retourne "" si la valeur est NULL
    private String texte(Cursor c, String colonne) {
        String valeur = c.getString(c.getColumnIndexOrThrow(colonne));
        return valeur == null ? "" : valeur;
    }

    // Données fictives insérées à la création de la base
    private void insererDonneesExemple(SQLiteDatabase db) {
        String modern = appContext.getString(R.string.style_modern);
        String minimalist = appContext.getString(R.string.style_minimalist);
        String sand = appContext.getString(R.string.color_sand);
        String terracotta = appContext.getString(R.string.color_terracotta);
        String iceWhite = appContext.getString(R.string.color_ice_white);

        long casa = insererProjet(db, "Appartement Casablanca",
                "Rénovation complète de l'appartement familial", 30000);
        long salon = insererPiece(db, casa, "Salon", "Salon principal",
                5.0, 4.0, 2.7, "", modern, sand + "|" + terracotta);
        insererMeuble(db, salon, 1, 1);
        insererMeuble(db, salon, 3, 1);
        insererMeuble(db, salon, 7, 2);
        long chambre = insererPiece(db, casa, "Chambre", "Chambre parentale",
                4.0, 3.5, 2.6, "", minimalist, iceWhite);
        insererMeuble(db, chambre, 12, 1);
        insererMeuble(db, chambre, 8, 1);

        long villa = insererProjet(db, "Villa Marrakech",
                "Décoration de la villa de vacances", 12000);
        long cuisine = insererPiece(db, villa, "Cuisine", "Cuisine ouverte",
                3.5, 3.0, 2.7, "", "", "");
        insererMeuble(db, cuisine, 5, 4);
    }
}