package org.example;

import java.util.ArrayList;
import java.util.List;

public class DocumentData {
    // Dati identificativi (Fattura)
    public String idFattura = "";
    public String dataFattura = "";

    // Gestione IBAN
    public String iban = "";                            // Usato per l'IBAN singolo della Fattura
    public List<String> iban_lista = new ArrayList<>(); // Usato per memorizzare tutti gli IBAN trovati nel Bonifico

    // Importi (Nome unico per entrambi i documenti)
    public double importo = 0.0;

    // Dati specifici Bonifico
    public String causale = "";

    @Override
    public String toString() {
        return "DocumentData{" +
                "idFattura='" + idFattura + '\'' +
                ", importo=" + importo +
                ", iban='" + iban + '\'' +
                ", iban_lista=" + iban_lista +
                '}';
    }
}