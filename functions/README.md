# Q-SCALP Real-Time Push Alerts (Firebase Cloud Functions + FCM)

Questa cartella contiene la Cloud Function pronta per inviare **notifiche push vere ad app chiusa** tramite Firebase Cloud Messaging (FCM), rispettando la preferenza di ogni utente (`Solo preferite` o `Tutte le crypto`).

## Deploy su Firebase (piano Blaze richiesto da Cloud Scheduler)

1. Installa Firebase CLI e accedi:
   ```bash
   npm install -g firebase-tools
   firebase login
   ```
2. Installa le dipendenze della funzione:
   ```bash
   cd functions && npm install && cd ..
   ```
3. Aggiungi la sezione `functions` al tuo deploy (o esegui direttamente specificando il progetto):
   ```bash
   firebase deploy --only functions --project gen-lang-client-0524744519
   ```

La funzione interroga Kraken Derivatives ogni minuto sul database Firestore configurato (`ai-studio-android-qscalp-42cf9b6d-4fa8-40c4-8d8b-f8d99a3c1e4d`), rileva movimenti rilevanti (`>= 1.2%` con cooldown di 15 minuti per simbolo) e invia notifiche ad alta priorità ai token FCM salvati in `users/{uid}.fcmToken`.
