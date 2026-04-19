package org.example;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.langchain4j.model.ollama.OllamaChatModel;
import java.time.Duration; // Aggiungi questo import in alto

public class AnalizzatoreIA {
    private final OllamaChatModel model;

    public AnalizzatoreIA() {
        String nomeModello = Config.get("app.llama.model", "llama3.2");
        int timeoutMIN = Config.getInt("app.llama3.timeoutMIN", 10);

        System.out.println(">>> Inizializzazione IA con modello: " + nomeModello);
        System.out.println(">>> Timeout impostato a: " + timeoutMIN + " minuti");

        this.model = OllamaChatModel.builder()
                .baseUrl("http://localhost:11434")
                .modelName(nomeModello) // <--- Adesso usa la variabile!
                .temperature(0.0)
                .timeout(Duration.ofMinutes(timeoutMIN))
                .build();
    }


    public DocumentData estraiDati(String testo, boolean isFattura) {
        String tipoDoc = isFattura ? "FATTURA" : "BONIFICO";

        // Log di inizio richiesta
        System.out.println("\n========================================");
        System.out.println(">>> INIZIO RICHIESTA LLAMA3 PER: " + tipoDoc);
        System.out.println("========================================");

        long startTime = System.currentTimeMillis();

        String prompt;
        if (isFattura) {
            prompt = "Analizza questa FATTURA e restituisci SOLO JSON con: idFattura (solo numero dopo N.), dataFattura (dopo DEL), iban (27 caratteri), importoTotale (valore Totale fattura).";
        } else {
            // Nuovo Prompt per il Bonifico come richiesto
            prompt = """
                Analizza questo documento di BONIFICO BANCARIO ed estrai le seguenti informazioni in formato JSON:

                1. iban_lista: Una lista di tutti gli IBAN presenti.
                   - Cerca stringhe che iniziano con 'IT'.
                   - ATTENZIONE: L'IBAN può contenere spazi (es. IT 60 X 02008...).
                   - Prendi tutto il codice di circa 27 caratteri.
                   - Cerca subito dopo o subito sotto la stringa 'IBAN' o 'Iban' o 'Beneficiario' o 'BENEFICIARIO'.
                2. importo: Il valore numerico del pagamento (es. 29.28 o 132,61). 
                   - Deve avere i decimali (virgola o punto). 
                   - Ignora numeri interi senza decimali (es. 2385) che potrebbero essere numeri di fattura. 
                   - Cerca subito dopo o subito sotto la voce 'Importo', da non confondere con la voce 'Totale operazione' o 'Totale' o 'Totale importo' che contiene la commissione.
                3. causale: Il testo completo della causale. se non è presente il campo causale restituire il contenuto del campo Comunicazioni al Beneficiario

                REQUISITI DI OUTPUT:
                - Rispondi ESCLUSIVAMENTE con un oggetto JSON.
                - Se un dato non è chiaro, scrivi 'NON_TROVATO'.
                - Struttura: {"iban_lista": ["IT...", "IT..."], "importo": 0.0, "causale": "..."}
                 REGOLA JSON: Non aggiungere virgole dopo l'ultimo elemento di una lista.
                 Rispondi SOLO con il JSON, senza introduzioni o commenti.   
                """;

        }


        String fullPrompt = "Testo:\n" + testo + "\n\n###\nRispondi ESCLUSIVAMENTE con un JSON.\n" + prompt;

        DocumentData d = new DocumentData();
        try {
            // Chiamata al modello
            String risposta = model.generate(fullPrompt);

            long endTime = System.currentTimeMillis();
            long tempoImpiegato = (endTime - startTime) / 1000;

            // Log della risposta e del tempo
            System.out.println(">>> RISPOSTA RICEVUTA PER: " + tipoDoc);
            System.out.println("Tempo di risposta: " + tempoImpiegato + " secondi");
            System.out.println("Contenuto grezzo:\n" + risposta);

            int start = risposta.indexOf("{");
            int end = risposta.lastIndexOf("}");

            if (start != -1 && end != -1) {
                String jsonStr = risposta.substring(start, end + 1);
                // Questa riga corregge l'errore della virgola dopo l'IBAN [",] -> "]"]
                jsonStr = jsonStr.replaceAll(",\\s*]", "]")
                        .replaceAll(",\\s*}", "}");
                JsonObject json = JsonParser.parseString(jsonStr).getAsJsonObject();

                if (isFattura) {
                    d.idFattura = json.has("idFattura") ? json.get("idFattura").getAsString().replaceAll("[^0-9]", "") : "";
                    d.dataFattura = json.has("dataFattura") ? json.get("dataFattura").getAsString() : "";
                    d.importo = json.has("importoTotale") ? json.get("importoTotale").getAsDouble() : 0.0;
                    d.iban = json.has("iban") ? json.get("iban").getAsString().replaceAll("\\s+", "") : "";
                } else {
                    // BONIFICO
                    d.causale = json.has("causale") ? json.get("causale").getAsString() : "";
                    d.importo = json.has("importo") ? json.get("importo").getAsDouble() : 0.0;

                    // Leggiamo la lista di IBAN
                    if (json.has("iban_lista") && json.get("iban_lista").isJsonArray()) {
                        json.get("iban_lista").getAsJsonArray().forEach(element -> {
                            d.iban_lista.add(element.getAsString().replaceAll("\\s+", ""));
                        });
                    }
                }
                d.iban = json.has("iban") ? json.get("iban").getAsString().replaceAll("\\s+", "") : "";
            }

        } catch (Exception e) {
            System.err.println("!!! ERRORE IA DURANTE " + tipoDoc + ": " + e.getMessage());
        }

        System.out.println(">>> FINE ANALISI " + tipoDoc);
        System.out.println("========================================\n");

        return d;
    }
    // Funzione di utilità per evitare errori se il campo manca
    private String getJsonString(JsonObject json, String key) {
        if (json.has(key) && !json.get(key).isJsonNull()) {
            return json.get(key).getAsString().trim();
        }
        return "";
    }
}