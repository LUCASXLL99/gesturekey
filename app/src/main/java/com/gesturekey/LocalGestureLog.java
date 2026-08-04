package com.gesturekey;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Banco de dados local (SQLite) para registrar os gestos reconhecidos.
 * Os dados ficam armazenados no próprio celular, sem precisar de internet.
 *
 * Como usar:
 *   1. Chamar LocalGestureLog.init(context) uma vez, no onCreate() da MainActivity.
 *   2. Chamar LocalGestureLog.log(nomeDoGesto) sempre que um gesto for disparado.
 *   3. Usar LocalGestureLog.getLogs() para consultar os registros salvos.
 */
public final class LocalGestureLog {

    // ── Nomes do banco e da tabela ──────────────────────────────────────────
    private static final String DB_NAME    = "gesture_log.db";
    private static final int    DB_VERSION = 1;

    private static final String TABLE      = "gesture_log";
    private static final String COL_ID     = "id";
    private static final String COL_TS     = "ts";    // timestamp em milissegundos
    private static final String COL_NOME   = "nome";  // nome do gesto

    // ── Instância estática do helper (inicializada em init()) ───────────────
    private static GestureDbHelper helper;

    // Classe não pode ser instanciada
    private LocalGestureLog() {}

    // ── Inicialização ───────────────────────────────────────────────────────

    /**
     * Inicializa o banco de dados local.
     * Deve ser chamado uma única vez em MainActivity.onCreate().
     *
     * @param ctx Contexto da aplicação (use getApplicationContext())
     */
    public static synchronized void init(Context ctx) {
        if (helper == null) {
            helper = new GestureDbHelper(ctx.getApplicationContext());
        }
    }

    // ── Gravação ────────────────────────────────────────────────────────────

    /**
     * Salva um registro de gesto no banco local.
     * Mesma assinatura do SupabaseLog.log() para facilitar a substituição.
     *
     * @param gestureName Nome do gesto reconhecido
     */
    public static void log(final String gestureName) {
        if (helper == null) return; // init() não foi chamado ainda

        // Executa em thread separada para não bloquear a UI
        new Thread(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();

            ContentValues values = new ContentValues();
            values.put(COL_TS,   System.currentTimeMillis());
            values.put(COL_NOME, gestureName);

            db.insert(TABLE, null, values);
            // Não precisa fechar: SQLiteOpenHelper gerencia a conexão
        }).start();
    }

    // ── Consulta ────────────────────────────────────────────────────────────

    /**
     * Retorna todos os registros salvos, do mais recente para o mais antigo.
     *
     * @return Lista de GestureEntry com id, timestamp e nome
     */
    public static List<GestureEntry> getLogs() {
        List<GestureEntry> list = new ArrayList<>();
        if (helper == null) return list;

        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TABLE,
                new String[]{COL_ID, COL_TS, COL_NOME},
                null, null, null, null,
                COL_TS + " DESC"   // mais recente primeiro
        );

        try {
            while (cursor.moveToNext()) {
                long   id   = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID));
                long   ts   = cursor.getLong(cursor.getColumnIndexOrThrow(COL_TS));
                String nome = cursor.getString(cursor.getColumnIndexOrThrow(COL_NOME));
                list.add(new GestureEntry(id, ts, nome));
            }
        } finally {
            cursor.close();
        }

        return list;
    }

    /**
     * Apaga todos os registros do banco (útil para testes ou reset).
     */
    public static void clearLogs() {
        if (helper == null) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete(TABLE, null, null);
    }

    // ── Modelo de dados ─────────────────────────────────────────────────────

    /** Representa uma linha da tabela gesture_log. */
    public static class GestureEntry {
        public final long   id;
        public final long   ts;    // milissegundos desde epoch
        public final String nome;

        GestureEntry(long id, long ts, String nome) {
            this.id   = id;
            this.ts   = ts;
            this.nome = nome;
        }

        @Override
        public String toString() {
            return "GestureEntry{id=" + id + ", ts=" + ts + ", nome='" + nome + "'}";
        }
    }

    // ── Helper SQLite ────────────────────────────────────────────────────────

    private static final class GestureDbHelper extends SQLiteOpenHelper {

        private static final String CREATE_TABLE =
                "CREATE TABLE " + TABLE + " ("
                + COL_ID   + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_TS   + " INTEGER NOT NULL, "
                + COL_NOME + " TEXT NOT NULL"
                + ");";

        GestureDbHelper(Context ctx) {
            super(ctx, DB_NAME, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL(CREATE_TABLE);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // Em versões futuras: migrar dados em vez de apagar
            db.execSQL("DROP TABLE IF EXISTS " + TABLE);
            onCreate(db);
        }
    }
}
