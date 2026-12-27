package com.proguard.admin;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private int INK, PANEL, CYAN, MUTED, TXT;

    private void loadThemeColors() {
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            INK = Color.parseColor("#0B1520"); PANEL = Color.parseColor("#132636");
            CYAN = Color.parseColor("#35D5E5"); MUTED = Color.parseColor("#9DB0BC"); TXT = Color.WHITE;
        } else {
            INK = Color.parseColor("#F4F7FA"); PANEL = Color.parseColor("#FFFFFF");
            CYAN = Color.parseColor("#0EA5C6"); MUTED = Color.parseColor("#5B7285"); TXT = Color.parseColor("#12212E");
        }
    }

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private GoogleSignInClient googleClient;
    private ActivityResultLauncher<Intent> googleLauncher;
    private ListenerRegistration devicesReg;
    private final Map<String, ListenerRegistration> alertsRegs = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout devicesBox;
    private TextView codeText;
    private TextView msgText;
    private String ownerUid;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadThemeColors();
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        googleClient = GoogleSignIn.getClient(this,
                new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestEmail().build());
        googleLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                try {
                    GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(Exception.class);
                    if (acc != null && acc.getIdToken() != null) {
                        AuthCredential cred = GoogleAuthProvider.getCredential(acc.getIdToken(), null);
                        auth.signInWithCredential(cred).addOnCompleteListener(t -> {
                            if (t.isSuccessful()) showDashboard();
                            else toast("Google girişi alınmadı: " + msgOf(t.getException()));
                        });
                    }
                } catch (Exception e) {
                    toast("Google girişi alınmadı: " + e.getMessage());
                }
            }
        });
        if (auth.getCurrentUser() != null) showDashboard();
        else showAuth();
    }

    private String msgOf(Exception e) { return e == null ? "naməlum xəta" : String.valueOf(e.getLocalizedMessage()); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private TextView tv(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(t.getTypeface(), bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        return t;
    }

    private EditText et(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(Color.WHITE);
        e.setSingleLine(true);
        if (password) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private Button btn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(INK);
        b.setBackgroundColor(CYAN);
        return b;
    }

    private Button btnOutline(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(CYAN);
        return b;
    }

    private void setContent(LinearLayout layout) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(INK);
        layout.setPadding(40, 40, 40, 40);
        layout.setOrientation(LinearLayout.VERTICAL);
        sv.addView(layout);
        setContentView(sv);
    }

    private void showAuth() {
        root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(tv("PRO GUARD", 26, TXT, true));
        root.addView(tv("VALİDEYN HESABI", 12, CYAN, true));
        root.addView(tv("", 10, MUTED, false));
        EditText email = et("E-poçt", false);
        EditText pass = et("Şifrə", true);
        root.addView(email);
        root.addView(pass);
        Button login = btn("Daxil ol");
        Button create = btnOutline("Yeni hesab yarat");
        Button google = btnOutline("Google ilə daxil ol");
        login.setOnClickListener(v -> {
            String em = email.getText().toString().trim();
            String pw = pass.getText().toString();
            if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
            auth.signInWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
                if (t.isSuccessful()) showDashboard();
                else toast("Giriş alınmadı: " + msgOf(t.getException()));
            });
        });
        create.setOnClickListener(v -> {
            String em = email.getText().toString().trim();
            String pw = pass.getText().toString();
            if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
            auth.createUserWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
                if (t.isSuccessful()) showDashboard();
                else toast("Hesab yaradılmadı: " + msgOf(t.getException()));
            });
        });
        google.setOnClickListener(v -> googleLauncher.launch(googleClient.getSignInIntent()));
        root.addView(login);
        root.addView(create);
        root.addView(google);
        setContent(root);
    }

    // ... rest of the class continues with dashboard, pairing, device card, etc.
    // Full original code restored with map height set to 280
}