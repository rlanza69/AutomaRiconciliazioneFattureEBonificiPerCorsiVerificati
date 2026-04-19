package org.example;

import io.github.bonigarcia.wdm.WebDriverManager;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.Select;

import javax.swing.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;


public class AutomazioneSicura {

    public static void main(String[] args) {
        // Formatter per date e log
        DateTimeFormatter dtfLog = DateTimeFormatter.ofPattern("HH:mm:ss");
        DateTimeFormatter dtfFile = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

        // Caricamento PERCORSI dalle Properties
        // Definiamo archivePath per primo perché serve da base per gli altri se mancano le properties
        String archivePath = Config.get("app.percorsi.archivio", System.getProperty("user.dir") + File.separator + "Archivio_Riconciliazioni");
        String downloadPath = System.getProperty("user.dir") + File.separator + "target" + File.separator + "downloads";

        // Percorsi specifici per Log e Report
        String percorsoLogs = Config.get("app.percorsi.logs", archivePath + File.separator + "Logs");
        String percorsoReport = Config.get("app.percorsi.report", archivePath + File.separator + "Report");

        // ATTIVAZIONE LOG
        attivaLogSuFile(percorsoLogs);
        System.out.println("[" + LocalDateTime.now().format(dtfLog) + "] Avvio Automazione...");

        // CREAZIONE FISICA DELLE DIRECTORIES
        File downloadDir = new File(downloadPath);
        File archiveDir = new File(archivePath);
        File reportDir = new File(percorsoReport);

        if (!downloadDir.exists()) downloadDir.mkdirs();
        if (!archiveDir.exists()) archiveDir.mkdirs();
        if (!reportDir.exists()) reportDir.mkdirs();

        // CONFIGURAZIONE BROWSER (Firefox)
        FirefoxOptions options = new FirefoxOptions();
        options.addPreference("browser.download.dir", downloadDir.getAbsolutePath());
        options.addPreference("browser.download.folderList", 2);
        options.addPreference("browser.helperApps.neverAsk.saveToDisk", "application/pdf");
        options.addPreference("pdfjs.disabled", true);

        WebDriverManager.firefoxdriver().setup();
        WebDriver driver = new FirefoxDriver(options);
        driver.manage().window().maximize();

        // FINESTRA DI SUPPORTO PER POP-UP
        JFrame finestraInPrimoPiano = new JFrame();
        finestraInPrimoPiano.setAlwaysOnTop(true);
        finestraInPrimoPiano.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        finestraInPrimoPiano.setLocationRelativeTo(null);

        List<String> reportSessione = new ArrayList<>();

        try {
            String urlIniziale = Config.get("app.url.navigazione.urlIniziale", "https://www.gestionaleaifes.it:8443/platform/admin/index");
            driver.get(urlIniziale);

            if (Config.get("app.notifiche.suono", "true").equals("true")) {
                avvisaConSuono();
            }
            JOptionPane.showMessageDialog(finestraInPrimoPiano, "Esegui il login. Quando sei nella Home, premi OK.");
            finestraInPrimoPiano.dispose(); // Distrugge la finestra invisibile dopo il click su OK

            Set<String> affiliatiGiaLavorati = new HashSet<>();
            String nomeVeroAffiliato = "";

            boolean continuaCiclo = true;
            while (continuaCiclo) {
                String nomeAffiliatoCorrente = "Sconosciuto";

                try {
                    File[] oldFiles = downloadDir.listFiles();
                    if (oldFiles != null) for (File f : oldFiles) f.delete();

        // FASE 1 - step 0: inizio FASE 1. La fase 1 di controllo congruenza bonifico - fatture dei corsi inizia a urlPagamentiCorsi
                    String urlPagamentiCorsi = Config.get("app.url.navigazione.urlPagamentiCorsi", "https://www.gestionaleaifes.it:8443/platform/admin/coursePaymentList");
                    driver.get(urlPagamentiCorsi);

                    Thread.sleep(3000);

        // FASE 1 - step 1: SELEZIONE RIGA ---------------------------------------------------
                   WebElement areaMainLista = driver.findElement(By.className("main"));
                    // Cerchiamo se esiste la tabella
                    List<WebElement> tabelle = areaMainLista.findElements(By.tagName("table"));

                    if (tabelle.isEmpty()) {
                        System.out.println("\n[" + dtfLog.format(LocalTime.now()) + "] INFO: Nessun pagamento trovato (Tabella assente).");
                        avvisaConSuono();
                        JOptionPane.showMessageDialog(finestraInPrimoPiano, "Non ci sono pagamenti da verificare. L'automazione terminerà.");
                        break; // Esce dal ciclo while principale
                    }

                    List<WebElement> righe = tabelle.get(0).findElements(By.cssSelector("tbody tr"));
                    WebElement rigaDaLavorare = null;

                    for (WebElement riga : righe) {
                        List<WebElement> celle = riga.findElements(By.tagName("td"));
                        if (celle.isEmpty()) continue;
                        String nome = celle.get(0).getText().trim();
                        if (!nome.isEmpty() && !nome.equalsIgnoreCase("Affiliato") && !nome.equalsIgnoreCase("Indietro") && !affiliatiGiaLavorati.contains(nome)) {
                            nomeAffiliatoCorrente = nome;
                            rigaDaLavorare = riga;
                            break;
                        }
                    }

                    if (rigaDaLavorare == null) break;

                    System.out.println("\n[" + dtfLog.format(LocalTime.now()) + "] >>> Elaborazione: " + nomeAffiliatoCorrente);
                    rigaDaLavorare.findElement(By.linkText("Esamina")).click();
                    Thread.sleep(4000);

        // FASE 1 - step 2: DOWNLOAD FATTURE E BONIFICO ----------------------------------------------------------------
                // step 2a: DOWNLOAD FILES ----------------------------------------------------------------
                    WebElement areaDettaglio = null;

                    areaDettaglio = driver.findElement(By.className("main"));;
                    nomeVeroAffiliato = areaDettaglio.findElement(By.tagName("b")).getText().trim();

                    // Creazione cartella per il deposito di fatture e bonifico
                    String tsCorrente = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
                    File cartellaAffiliato = new File(archiveDir, nomeAffiliatoCorrente.replaceAll("[^a-zA-Z0-9]", "_") + "_" + tsCorrente);
                    if (!cartellaAffiliato.exists()) cartellaAffiliato.mkdirs();

                    reportSessione.add("\n--- Elaborazione: " + nomeAffiliatoCorrente + " ---");

                    Set<String> linkFattureSet = new HashSet<>();
                    List<WebElement> righeDett = areaDettaglio.findElements(By.tagName("tr"));
                    for (WebElement rd : righeDett) {
                        List<WebElement> c = rd.findElements(By.tagName("td"));
                        if (c.size() >= 4) try { linkFattureSet.add(c.get(3).findElement(By.tagName("a")).getText().trim()); } catch (Exception e) {}
                    }

                    List<File> fatture = new ArrayList<>();
                    int conteggioFatture = 1;
                    for (String l : linkFattureSet) {
                        long tClickFattura = System.currentTimeMillis();
                        driver.findElement(By.linkText(l)).click();
                        File f = catturaSpostaEPulisceNome(downloadDir, cartellaAffiliato, tClickFattura);
                        if (f != null) {
                            fatture.add(f);
                            reportSessione.add("   [Download] Fattura " + conteggioFatture + ": " + f.getName());
                            conteggioFatture++;
                        }
                    }

                    long tClickBonifico = System.currentTimeMillis();
                    areaDettaglio.findElement(By.linkText("Visualizza file")).click();
                    File bonifico = catturaSpostaEPulisceNome(downloadDir, cartellaAffiliato, tClickBonifico);
                    if (bonifico != null) {
                        reportSessione.add("   [Download] Bonifico: " + bonifico.getName());
                    }

                    Thread.sleep(Config.getInt("app.download.pausa-finale-ms", 8000));

                //  step 2b: CONTROLLO FILES -----------------------------------------------------------------------
                    System.out.println("Verifica file nella cartella temporanea...");

                    // CONTROLLO PRESENZA
                    File[] files = cartellaAffiliato.listFiles();
// step 2b: CONTROLLO FILES -----------------------------------------------------------------------
                    System.out.println("Verifica integrità download...");

// Controlliamo se le liste che abbiamo popolato durante i download sono vuote
                    boolean mancaFattura = fatture.isEmpty();
                    boolean mancaBonifico = (bonifico == null);

                    if (mancaFattura || mancaBonifico) {
                        String motivoErrore = "⚠️ ATTENZIONE: Download incompleto per " + nomeAffiliatoCorrente + ":\n";
                        if (mancaFattura) motivoErrore += "   - Nessuna FATTURA trovata sul portale.\n";
                        if (mancaBonifico) motivoErrore += "   - Nessun BONIFICO trovato sul portale.\n";

                        // Aggiungiamo il dettaglio esplicito al report per tua moglie
                        reportSessione.add(motivoErrore);

                        // Suono e messaggio a video per decidere cosa fare
                        if (Config.get("app.notifiche.suono", "true").equals("true")) avvisaConSuono();

                        JOptionPane.showMessageDialog(finestraInPrimoPiano, motivoErrore + "\nLa riga verrà saltata.", "Documenti Mancanti", JOptionPane.WARNING_MESSAGE);

                        // Lanciamo l'eccezione con il messaggio esplicito che finirà nei LOG tecnici
                        throw new Exception("Documenti mancanti: " + (mancaFattura ? "[Fattura] " : "") + (mancaBonifico ? "[Bonifico]" : ""));
                    }

                    // CONTROLLO ESTENSIONI
                    boolean formatoNonSupportato = false;
                    StringBuilder listaFileStr = new StringBuilder();
                    List<DocumentData> datiFatture;
                    Set<String> idFattureGiaLette;
                    double sommaFatture;
                    DocumentData datiBonifico;
                    for (File f : files) {
                        String nomeLower = f.getName().toLowerCase();
                        listaFileStr.append("- ").append(f.getName()).append("\n");
                        if (!nomeLower.endsWith(".pdf")) {
                            formatoNonSupportato = true;
                        }
                    }

                    if (formatoNonSupportato) {
                        String msgImmagine = "⚠️ ATTENZIONE: Rilevato file non-PDF (PNG/JPG).\n\n" +
                                "File trovati:\n" + listaFileStr.toString() + "\n" +
                                "L'IA può analizzare solo PDF. Vuoi saltare questa riga e gestirla a mano?";
                        if (Config.get("app.notifiche.suono", "true").equals("true")) {
                            avvisaConSuono();
                        }
                        int sceltaImmagine = JOptionPane.showConfirmDialog(null, msgImmagine, "Formato file non supportato", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

                        if (sceltaImmagine == JOptionPane.YES_OPTION) {
                            throw new Exception("Gestione manuale richiesta per formato file (Immagine)");
                        } else {
                            // Se preme NO, lo script proverebbe a continuare, ma crasherebbe dopo.
                            // Meglio bloccare comunque o chiedere l'uscita.
                            throw new Exception("Impossibile procedere automaticamente con file immagine.");
                        }
                    }

        // FASE 1 - step 3: ANALISI IA - Se arriviamo qui, sono tutti PDF. Procediamo con l'analisi IA...
                    // step 3a: analisi delle fatture
                    System.out.println("Tutti i file sono PDF. Avvio Llama3...");
                    AnalizzatoreIA ia = new AnalizzatoreIA();;
                    datiFatture = new ArrayList<>();
                    idFattureGiaLette = new HashSet<>();
                    sommaFatture = 0;
                    int maxCaratteriDelTestoPerIA = Config.getInt("app.llama3.max-caratteri",5000);

                    for (File f : fatture) {
                        String testoFattura = estraiTestoPDF(f.getAbsolutePath());
                        DocumentData datiFattura = ia.estraiDati(testoFattura.substring(0, Math.min(testoFattura.length(), maxCaratteriDelTestoPerIA)), true);

                        String idFattura = String.valueOf(datiFattura.idFattura);
                        if (idFattureGiaLette.contains(idFattura)) {
                            System.out.println("⚠️ Saltata analisi duplicata per ID: " + idFattura);
                            continue;
                        }
                        idFattureGiaLette.add(idFattura);
                        datiFatture.add(datiFattura);
                        sommaFatture += datiFattura.importo;
                    }
                    sommaFatture = Math.round(sommaFatture * 100.0) / 100.0;

                    // step 3b: analisi del bonifico
                    String testoBonifico = estraiTestoPDF(bonifico.getAbsolutePath());
                    datiBonifico = ia.estraiDati(testoBonifico.substring(0, Math.min(testoBonifico.length(), maxCaratteriDelTestoPerIA)), false);

                    System.out.println("[" + dtfLog.format(LocalTime.now()) + "] VERIFICA: " + sommaFatture + "€ == " + datiBonifico.importo + "€");

        // FASE 1 - step 4: CLICK SU "Seleziona tutti" ---
                    try {
                        System.out.println("[" + dtfLog.format(LocalTime.now()) + "] Clicco su 'Seleziona tutti'...");
                        WebElement btnSelezionaTutti = driver.findElement(By.xpath("//input[@value='Seleziona tutti']"));

                        // Usiamo il JavaScript Click per sicurezza, dato che la pagina è densa di elementi
                        JavascriptExecutor jsSel = (JavascriptExecutor) driver;
                        jsSel.executeScript("arguments[0].scrollIntoView(true);", btnSelezionaTutti);
                        Thread.sleep(500);
                        jsSel.executeScript("arguments[0].click();", btnSelezionaTutti);
                    } catch (Exception eSel) {
                        System.out.println("Avviso: Tasto 'Seleziona tutti' non trovato o già selezionato.");
                    }

        // FASE 1 - step 5: CONTROLLO CONGRUENZA TRA FATTURE e BONIFICO e POP-UP DI RIEPILOGO CON CONTROLLO IBAN TOLLERANTE ---
                    StringBuilder riepilogo = new StringBuilder();
                    riepilogo.append("Affiliato: ").append(nomeVeroAffiliato).append("\n\n");

                    // 5a Prepariamo la lista degli IBAN del bonifico (tutti puliti e in maiuscolo)
                    List<String> listaIbanBonificoPuliti = new ArrayList<>();
                    if (datiBonifico.iban_lista != null) {
                        for (String s : datiBonifico.iban_lista) {
                            listaIbanBonificoPuliti.add(s.replace(" ", "").trim().toUpperCase());
                        }
                    }
                    boolean tuttiIbanOK = true;

                    List<String> idFatturaMancantiInCausale = new ArrayList<>();
                    String causaleUpper = datiBonifico.causale.toUpperCase();

                    // 5b Confonto IBAN tra Fatture e bonifico
                    for (DocumentData df : datiFatture) {
                        // IBAN della fattura corrente
                        String ibanF = df.iban.replace(" ", "").trim().toUpperCase();
                        String idFattura = String.valueOf(df.idFattura).trim();
                        riepilogo.append("Fattura ").append(idFattura).append(": € ").append(df.importo);

                        // Verifichiamo se il numero fattura è contenuto nella causale estratta dall'IA
                        if (!causaleUpper.contains(idFattura)) {
                            idFatturaMancantiInCausale.add(idFattura);
                        }
                        // LOGICA DI CONFRONTO NELLA LISTA
                        boolean coincidenzaIban = false;

                        for (String ibanB : listaIbanBonificoPuliti) {
                            // 1. Confronto esatto
                            if (ibanF.equals(ibanB)) {
                                coincidenzaIban = true;
                                break;
                            }

                            // 2. Confronto tollerante (rimozione zeri)
                            String ibanF_senzaZeri = ibanF.replace("0", "");
                            String ibanB_senzaZeri = ibanB.replace("0", "");
                            if (ibanF_senzaZeri.equals(ibanB_senzaZeri) && Math.abs(ibanF.length() - ibanB.length()) <= 1) {
                                coincidenzaIban = true;
                                break;
                            }
                        }

                        if (coincidenzaIban) {
                            riepilogo.append(" [IBAN OK]");
                        } else {
                            riepilogo.append(" ⚠️ IBAN DIVERSO!");
                            tuttiIbanOK = false;
                        }
                        riepilogo.append("\n");
                    }

                // step 5c: Confrontiamo gli importi e mostriamo il riepilogo
// --- NUOVA LOGICA DI VERIFICA CON TOLLERANZA ---
                    double differenza = datiBonifico.importo - sommaFatture;
                    double sogliaCommissioni = (double) Config.getInt("app.validazione.soglia-commissioni", 3);

                    boolean importiIdentici = Math.abs(sommaFatture - datiBonifico.importo) < 0.01;
                    // Verifichiamo se il bonifico è superiore alle fatture ma entro i 3€ (o quanto messo in properties)
                    boolean entroSogliaCommissioni = differenza > 0 && differenza <= sogliaCommissioni;

                    riepilogo.append("----------------------------\n");
                    riepilogo.append("TOTALE FATTURE: € ").append(sommaFatture).append("\n");
                    riepilogo.append("IMPORTO BONIFICO: € ").append(datiBonifico.importo).append("\n");
                    riepilogo.append("IBAN TROVATI NEL BONIFICO: ").append(datiBonifico.iban_lista).append("\n\n");
                    riepilogo.append("CAUSALE ESTRATTA: ").append(datiBonifico.causale).append("\n\n");

                    // Aggiorniamo l'esito visivo nel riepilogo
                    if (importiIdentici) {
                        riepilogo.append("ESITO IMPORTI: ✅ OK\n");
                    } else if (entroSogliaCommissioni) {
                        riepilogo.append("ESITO IMPORTI: ⚠️ LIEVE DISCREPANZA (Possibile commissione: € " + String.format("%.2f", differenza) + ")\n");
                    } else {
                        riepilogo.append("ESITO IMPORTI: ❌ KO (DISCREPANZA ECCESSIVA)\n");
                    }

                    riepilogo.append("ESITO IBAN: ").append(tuttiIbanOK ? "✅ COINCIDENTI (o tollerati)\n" : "⚠️ VERIFICARE IBAN!\n");

                    boolean causaleOK = idFatturaMancantiInCausale.isEmpty();
                    if (causaleOK) {
                        riepilogo.append("ESITO CAUSALE: ✅ OK (La causale del bonifico contiene tutte le fatture)\n");
                    } else {
                        riepilogo.append("ESITO CAUSALE: ⚠️ ATTENZIONE! Fatture non trovate nella causale del bonifico: ").append(idFatturaMancantiInCausale);
                    }


                    // --- GESTIONE DELLE AZIONI ---
                    // Se c'è un problema di IBAN, o di CAUSALE, o una commissione accettabile, apriamo la cartella
                    if (!tuttiIbanOK || !causaleOK || entroSogliaCommissioni) {
                        if (Config.get("app.notifiche.suono", "true").equals("true")) avvisaConSuono();
                        System.out.println("Apertura cartella per controllo manuale (IBAN/Causale/Discrepanza)...");
                        try {
                            java.awt.Desktop.getDesktop().open(cartellaAffiliato);
                        } catch (Exception e) {
                            System.err.println("Impossibile aprire la cartella: " + e.getMessage());
                        }
                    }


                    if (!importiIdentici && !entroSogliaCommissioni) {
                        // CASO 1: Errore bloccante (differenza troppo alta o bonifico minore delle fatture)
                        if (Config.get("app.notifiche.suono", "true").equals("true")) avvisaConSuono();
                        JOptionPane.showMessageDialog(finestraInPrimoPiano, riepilogo.toString() + "\n\nImpossibile procedere automaticamente.", "ERRORE CRITICO", JOptionPane.ERROR_MESSAGE);
                        throw new Exception("Discrepanza importi non tollerabile.");

                    } else {
                        String[] opzioni = {"Procedi", "Annulla"};
                        int sceltaFase1 = JOptionPane.showOptionDialog(finestraInPrimoPiano,
                                riepilogo.toString() + "\n\nVuoi procedere con la registrazione?",
                                "Riepilogo Analisi IA",
                                JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, opzioni, opzioni[0]);

                        if (sceltaFase1 != 0) {
                            throw new Exception("Operazione annullata dall'utente.");
                        }

                        System.out.println("[" + dtfLog.format(LocalTime.now()) + "] L'utente ha approvato.");

        // FASE 1 - step 6: procediamo
                // step 6a: click su "Procedi"
                        System.out.println("[" + dtfLog.format(LocalTime.now()) + "]" + "Adesso eseguo il click su 'Procedi' sul sito...");
                        WebElement btnProcedi = driver.findElement(By.xpath("//input[@value='Procedi']"));
                        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", btnProcedi);

                // step 6b: accettazione del pop-up di conferma che appare dopo il click del tasto "Procedi"
                        Thread.sleep(1500); // Aspettiamo che il browser lo faccia apparire
                        try {
                               driver.switchTo().alert().accept();
                               System.out.println("✅ Pop-up 'Procedere?' accettato automaticamente.");
                            } catch (Exception eAlert) {
                               System.out.println("Avviso: Nessun pop-up di conferma rilevato, procedo oltre.");
                            }
                        Thread.sleep(3000); // Aspettiamo il salvataggio prima di cambiare pagina
                    }
        // FASE 1: FINE
        // FASE 2: INIZIO
        // in questa seconda fase viene associato il bonifico alle fatture del cliente nella sezione di riconciliazione


        // FASE 1 step 0: navigazione nella sezione di riconciliazione
                    System.out.println("[" + dtfLog.format(LocalTime.now()) + "] Caricamento pagina report per: " + nomeVeroAffiliato);
                    driver.findElement(By.linkText("Per affiliato")).click();

                    // Creiamo un'attesa esplicita di massimo 30 secondi
                    org.openqa.selenium.support.ui.WebDriverWait wait = new org.openqa.selenium.support.ui.WebDriverWait(driver, java.time.Duration.ofSeconds(30));

        //FASE 1 step 1: selezione dell'affiliato e csricamento della sua pagina
                // step 1b: click sulla prima riga della lista degli affiliati che è anche il campo di ricerca
                    try {
                        // Aspettiamo che il menu a tendina sia visibile e cliccabile
                        WebElement dropdownAffiliati = wait.until(org.openqa.selenium.support.ui.ExpectedConditions.elementToBeClickable(By.id("aId")));

                        Select sel = new Select(dropdownAffiliati);
                        try {
                            sel.selectByVisibleText(nomeVeroAffiliato);
                        } catch (Exception e) {
                            for (WebElement opt : sel.getOptions()) {
                                if (opt.getText().contains(nomeVeroAffiliato)) {
                                    opt.click();
                                    break;
                                }
                            }
                        }

                        // Tasto Cerca con JavaScript Click (per evitare l'errore 'obscured' di prima)
                        WebElement btnCerca = driver.findElement(By.xpath("//input[@value='Cerca']"));
                        JavascriptExecutor jsCerca = (JavascriptExecutor) driver;
                        jsCerca.executeScript("arguments[0].scrollIntoView(true);", btnCerca);
                        Thread.sleep(500);
                        jsCerca.executeScript("arguments[0].click();", btnCerca);

                        System.out.println("Ricerca avviata.");
                        // Aspettiamo che appaia il campo di upload file per essere sicuri che la tabella sia carica
                        wait.until(org.openqa.selenium.support.ui.ExpectedConditions.presenceOfElementLocated(By.cssSelector("input[type='file']")));

                    } catch (Exception eNav) {
                        throw new Exception("Errore durante il caricamento della pagina report: " + eNav.getMessage());
                    }
                    Thread.sleep(4000);

        // FASE 2 - step 2: popolo la pagina dell'affiliato
                    // step 2a: carico il path del bonifico
                    driver.findElement(By.cssSelector("input[type='file']")).sendKeys(bonifico.getAbsolutePath());

                    // step 2b: spunto le fatture recuperate nella FASE 1
                    int spuntate = 0;
                    JavascriptExecutor js = (JavascriptExecutor) driver;
                    List<WebElement> righeRep = driver.findElements(By.cssSelector("table tr"));
                    for (DocumentData df : datiFatture) {
                        for (WebElement r : righeRep) {
                            List<WebElement> c = r.findElements(By.tagName("td"));
                            if (c.size() > 1 && c.get(1).getText().trim().equals(String.valueOf(df.idFattura))) {
                                WebElement cb = c.get(0).findElement(By.tagName("input"));
                                js.executeScript("arguments[0].scrollIntoView(true);", cb);
                                if (!cb.isSelected()) js.executeScript("arguments[0].click();", cb);
                                spuntate++; break;
                            }
                        }
                    }

                    if (spuntate != datiFatture.size()) throw new Exception("Mancata spunta: " + spuntate + "/" + datiFatture.size());

                    // step 2c: valorizzazione del campo CRO con un "NO"
                    System.out.println("Inserimento CRO...");
                    WebElement campoCro = driver.findElement(By.name("cro"));
                    campoCro.clear();
                    campoCro.sendKeys("NO");
                    Thread.sleep(1000);

        // FASE 2 - step 3: pop-up per chiedere conferma ad eseguire "Registra"
                    String[] opzioni = {"Inserisci (Registra)", "Annulla (Esci)", "Ferma tutto"};
                    if (Config.get("app.notifiche.suono", "true").equals("true")) {
                        avvisaConSuono();
                    }
                    int scelta = JOptionPane.showOptionDialog(finestraInPrimoPiano,
                            "Affiliato: " + nomeVeroAffiliato + "\n" +
                                    "Fatture spuntate con successo.\n" +
                                    "Cosa vuoi fare adesso?",
                            "Controllo Manuale - Fase Finale",
                            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opzioni, opzioni[1]);

                    JavascriptExecutor jsFinale = (JavascriptExecutor) driver;
                    String valoreTastoCercato = "";

                    if (scelta == 0) {
                        valoreTastoCercato = "Inserisci";
                        reportSessione.add("   └─ Fase 2: Registrazione completata con successo.");
                        System.out.println("L'utente ha scelto di REGISTRARE.");
                    } else if (scelta == 1) {
                        valoreTastoCercato = "Annulla";
                        reportSessione.add("   └─ Fase 2: Operazione annullata manualmente.");
                        System.out.println("L'utente ha scelto di ANNULLARE.");
                    } else {
                        throw new Exception("Operazione interrotta dall'utente.");
                    }


                    try {
                        WebElement btnFinale = driver.findElement(By.xpath("//input[@value='" + valoreTastoCercato + "']"));
                        jsFinale.executeScript("arguments[0].scrollIntoView(true);", btnFinale);
                        Thread.sleep(500);
                        jsFinale.executeScript("arguments[0].click();", btnFinale);

                        System.out.println("✅ Tasto " + valoreTastoCercato + " premuto con successo.");

                        if (valoreTastoCercato.equals("Inserisci")) {
                            reportSessione.add("✅ " + nomeAffiliatoCorrente + " - REGISTRATO CORRETTAMENTE");
                        } else {
                            reportSessione.add("⚠️ " + nomeAffiliatoCorrente + " - Elaborato ma ANNULLATO manualmente");
                        }

                        affiliatiGiaLavorati.add(nomeAffiliatoCorrente);

                    } catch (Exception eClick) {
                        throw new Exception("Errore durante la pressione del tasto " + valoreTastoCercato + ": " + eClick.getMessage());
                    }

                } catch (Exception e) {
                    System.err.println("Errore: " + e.getMessage());
                    if (!nomeAffiliatoCorrente.equals("Sconosciuto")) {
                        affiliatiGiaLavorati.add(nomeAffiliatoCorrente);
                        reportSessione.add("❌ " + nomeAffiliatoCorrente + " - Fallito: " + e.getMessage());
                    }
                }
        //FASE 2: FINE

                if (Config.get("app.notifiche.suono", "true").equals("true")) {
                    avvisaConSuono();
                }
                int risp = JOptionPane.showConfirmDialog(finestraInPrimoPiano, "Prossima riga?", "Ciclo", JOptionPane.YES_NO_OPTION);
                if (risp != JOptionPane.YES_OPTION) continuaCiclo = false;
            }
        } catch (Exception e) {
        System.err.println("ERRORE FATALE: " + e.getMessage());
        e.printStackTrace(); // Utile per il debug nei log
        } finally {
            scriviReportSuFile(reportSessione, archivePath);
            if (driver != null) {
                driver.quit();
                System.out.println("Browser chiuso. Sessione terminata.");
                // Forza la chiusura di tutti i thread attivi e restituisce il controllo al terminale
                System.exit(0);
            }
        }
    }

    private static String estraiTestoPDF(String percorso) throws IOException {
        File file = new File(percorso);
        int controlliIntegrita = Config.getInt("app.pdf.controlli-integrita", 10);

        // Attendi finché il file non ha un contenuto
        for (int i = 0; i < controlliIntegrita; i++) {
            if (file.exists() && file.length() > 0) break;
            try { Thread.sleep(500); } catch (InterruptedException e) {}
        }

        try (PDDocument document = PDDocument.load(file)) {
            return new PDFTextStripper().getText(document);
        }
    }

    private static File catturaSpostaEPulisceNome(File downloadDir, File destinazioneDir, long timestampInizio) throws Exception {
        File trovato = null;

        // 1. Aspettiamo il file (max 15 secondi)
        int maxTentativi = Config.getInt("app.download.max-tentativi", 40);
        for (int i = 0; i < maxTentativi; i++) {
            File[] files = downloadDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    // Controllo: file nuovo, non temporaneo
                    if (f.isFile() && f.lastModified() >= (timestampInizio - 500) &&
                            !f.getName().endsWith(".part") && !f.getName().endsWith(".tmp") && !f.getName().endsWith(".crdownload")) {
                        trovato = f;
                        break;
                    }
                }
            }
            if (trovato != null) break;
            Thread.sleep(500);
        }

        if (trovato != null) {
            // 2. Pulizia immediata del nome (rimuove " (1)", " (2)", ecc. prima dell'estensione)
            // Esempio: "fattura (1).pdf" -> "fattura.pdf"
            String nomePulito = trovato.getName().replaceAll("\\s\\(\\d+\\)(?=\\.[^.]+$)", "");

            File fileDestinazione = new File(destinazioneDir, nomePulito);

            // 3. Spostamento (se esiste già un file con lo stesso nome nella Temp, lo sovrascrive)
            Files.move(trovato.toPath(), fileDestinazione.toPath(), StandardCopyOption.REPLACE_EXISTING);

            System.out.println("Catturato e pulito: " + nomePulito);
            return fileDestinazione;
        }
        return null;
    }

    private static void avvisaConSuono() {
        java.awt.Toolkit.getDefaultToolkit().beep();
    }

    private static void scriviReportSuFile(List<String> reportSessione, String archivePath) {
        if (reportSessione.isEmpty()) return;

        DateTimeFormatter dtfFile = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
        String ts = LocalDateTime.now().format(dtfFile);

        // Leggiamo il percorso dalla property, con fallback sul percorso archivio + /Report
        String percorsoReport = Config.get("app.percorsi.report", archivePath + File.separator + "Report");

        File cartellaReport = new File(percorsoReport);
        if (!cartellaReport.exists()) cartellaReport.mkdirs();

        File fileReport = new File(cartellaReport, "Report_Finale_" + ts + ".txt");

        try (PrintWriter pw = new PrintWriter(new FileWriter(fileReport))) {
            pw.println("==============================================");
            pw.println("REPORT RICONCILIAZIONE - " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
            pw.println("==============================================\n");

            for (String r : reportSessione) {
                pw.println(r);
            }
            System.out.println("✅ Report sessione salvato correttamente in: " + fileReport.getAbsolutePath());
        } catch (Exception e) {
            System.err.println("❌ Errore durante il salvataggio del report: " + e.getMessage());
        }
    }

    private static void attivaLogSuFile(String percorsoLogs) {
        try {
            File cartella = new File(percorsoLogs);
            if (!cartella.exists()) cartella.mkdirs();

            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            File fileLog = new File(cartella, "log_" + ts + ".txt");

            // 1. Salviamo la console ORIGINALE (per evitare il loop infinito)
            PrintStream consoleOriginale = System.out;
            FileOutputStream fos = new FileOutputStream(fileLog, true);

            // 2. Creiamo il dirottatore
            PrintStream multiOut = new PrintStream(new OutputStream() {
                @Override
                public void write(int b) throws IOException {
                    consoleOriginale.write(b); // Scrive sulla console vera (quella salvata)
                    fos.write(b);              // Scrive sul file
                }

                @Override
                public void flush() throws IOException {
                    consoleOriginale.flush();
                    fos.flush();
                }
            });

            // 3. Impostiamo il dirottatore come standard
            System.setOut(multiOut);
            System.setErr(multiOut);

            System.out.println("\n--- SESSIONE AVVIATA: " + LocalDateTime.now() + " ---");
        } catch (Exception e) {
            // Se fallisce qui, usiamo la classe standard per non andare in errore
            java.lang.System.err.println("Impossibile attivare il log su file: " + e.getMessage());
        }
    }
}

