package it.patti;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public final class PattiPlugin extends JavaPlugin implements Listener {
    enum Condizione {
        TOCCARE("Non toccare %s", Material.IRON_SWORD),
        AVVICINARSI("Non avvicinarti a %s (8 blocchi)", Material.LEATHER_BOOTS),
        DIAMANTI("Non scavare diamanti", Material.DIAMOND_ORE);
        final String testo; final Material icona;
        Condizione(String testo, Material icona) { this.testo = testo; this.icona = icona; }
    }

    enum Punizione {
        MORTE("Morte", Material.SKELETON_SKULL),
        FULMINE("Fulmine", Material.LIGHTNING_ROD),
        MALEDIZIONE("Maledizione (2 minuti)", Material.WITHER_ROSE);
        final String testo; final Material icona;
        Punizione(String testo, Material icona) { this.testo = testo; this.icona = icona; }
    }

    record Patto(UUID vincolato, UUID protetto, String nomeProtetto, Condizione condizione,
                 Punizione punizione, long scadenza) {   // scadenza 0 = per sempre
        String testo() { return condizione.testo.formatted(nomeProtetto); }
    }

    /** Menu aperto: ricorda le scelte fatte finora. */
    static final class Menu implements InventoryHolder {
        final UUID proponente, vincolato, protetto;
        final String nomeProtetto;
        Condizione condizione;
        Punizione punizione;
        int minuti;
        int passo = 1; // 1 condizione, 2 punizione, 3 durata, 4 accettazione
        Inventory inv;
        Menu(UUID proponente, UUID vincolato, UUID protetto, String nomeProtetto) {
            this.proponente = proponente; this.vincolato = vincolato;
            this.protetto = protetto; this.nomeProtetto = nomeProtetto;
        }
        @Override public Inventory getInventory() { return inv; }
    }

    enum Colore {
        ROSSO("Rosso", Material.RED_WOOL, 0xFF2020), ARANCIONE("Arancione", Material.ORANGE_WOOL, 0xFF8C00),
        GIALLO("Giallo", Material.YELLOW_WOOL, 0xFFE600), VERDE("Verde", Material.LIME_WOOL, 0x30E030),
        AZZURRO("Azzurro", Material.LIGHT_BLUE_WOOL, 0x30C8FF), BLU("Blu", Material.BLUE_WOOL, 0x2040FF),
        VIOLA("Viola", Material.PURPLE_WOOL, 0x9B30FF), ROSA("Rosa", Material.PINK_WOOL, 0xFF60C0),
        BIANCO("Bianco", Material.WHITE_WOOL, 0xFFFFFF);
        final String nome; final Material icona; final int rgb;
        Colore(String nome, Material icona, int rgb) { this.nome = nome; this.icona = icona; this.rgb = rgb; }
    }

    static final class MenuColore implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private final List<Patto> patti = new ArrayList<>();

    @Override
    public void onEnable() {
        carica();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender chi, Command comando, String etichetta, String[] args) {
        if (comando.getName().equals("colore")) {
            if (chi instanceof Player p) apriColori(p);
            return true;
        }
        if (!(chi instanceof Player p) || args.length < 1 || args.length > 2) return false;
        Player vincolato = getServer().getPlayerExact(args[0]);
        Player protetto = args.length == 2 ? getServer().getPlayerExact(args[1]) : p;
        if (vincolato == null || protetto == null) {
            p.sendMessage("Giocatore non online.");
        } else if (vincolato.equals(p) || vincolato.equals(protetto)) {
            p.sendMessage("Scegli giocatori diversi.");
        } else {
            apri(p, new Menu(p.getUniqueId(), vincolato.getUniqueId(), protetto.getUniqueId(), protetto.getName()));
        }
        return true;
    }

    private void apri(Player p, Menu m) {
        String titolo = switch (m.passo) {
            case 1 -> "Scegli la condizione";
            case 2 -> "Scegli la punizione";
            case 3 -> "Scegli la durata";
            default -> "Accetti il patto?";
        };
        m.inv = Bukkit.createInventory(m, 9, Component.text(titolo));
        switch (m.passo) {
            case 1 -> {
                for (Condizione c : Condizione.values())
                    m.inv.setItem(2 + c.ordinal() * 2, icona(c.icona, c.testo.formatted(m.nomeProtetto)));
            }
            case 2 -> {
                for (Punizione x : Punizione.values()) m.inv.setItem(2 + x.ordinal() * 2, icona(x.icona, x.testo));
            }
            case 3 -> {
                m.inv.setItem(2, icona(Material.CLOCK, "10 minuti"));
                m.inv.setItem(4, icona(Material.COMPASS, "1 ora"));
                m.inv.setItem(6, icona(Material.BEDROCK, "Per sempre"));
            }
            default -> {
                String durata = m.minuti == 0 ? "per sempre" : m.minuti + " minuti";
                m.inv.setItem(2, icona(Material.LIME_WOOL, "Accetto"));
                m.inv.setItem(4, icona(Material.PAPER, m.condizione.testo.formatted(m.nomeProtetto),
                        "Punizione: " + m.punizione.testo, "Durata: " + durata));
                m.inv.setItem(6, icona(Material.RED_WOOL, "Rifiuto"));
            }
        }
        p.openInventory(m.inv);
    }

    private ItemStack icona(Material tipo, String nome, String... righe) {
        ItemStack i = new ItemStack(tipo);
        i.editMeta(meta -> {
            meta.displayName(Component.text(nome, NamedTextColor.GOLD));
            meta.lore(Arrays.stream(righe).map(r -> (Component) Component.text(r, NamedTextColor.GRAY)).toList());
        });
        return i;
    }

    private void apriColori(Player p) {
        MenuColore m = new MenuColore();
        m.inv = Bukkit.createInventory(m, 9, Component.text("Scegli il tuo colore"));
        for (Colore c : Colore.values()) m.inv.setItem(c.ordinal(), icona(c.icona, c.nome));
        p.openInventory(m.inv);
    }

    @EventHandler
    public void onEntrata(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (getConfig().contains("colori." + p.getUniqueId())) return; // già scelto
        getServer().getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) apriColori(p);
        }, 40);
    }

    private Color colore(UUID id) {
        return Color.fromRGB(Colore.valueOf(getConfig().getString("colori." + id, "BIANCO")).rgb);
    }

    /** Anelli che si allargano, alternando i colori dei due giocatori. */
    private void onda(Location centro, Color primo, Color secondo) {
        World mondo = centro.getWorld();
        mondo.playSound(centro, Sound.BLOCK_BEACON_ACTIVATE, 2f, 1.2f);
        new BukkitRunnable() {
            double raggio = 1;
            @Override public void run() {
                int punti = (int) (raggio * 12);
                for (int i = 0; i < punti; i++) {
                    double a = 2 * Math.PI * i / punti;
                    Particle.DustOptions polvere = new Particle.DustOptions(i / 4 % 2 == 0 ? primo : secondo, 1.8f);
                    mondo.spawnParticle(Particle.DUST, centro.clone().add(Math.cos(a) * raggio, 1, Math.sin(a) * raggio),
                            1, 0, 0, 0, 0, polvere);
                }
                raggio += 0.6;
                if (raggio > 12) cancel();
            }
        }.runTaskTimer(this, 0, 1);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuColore) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot < 0 || slot >= Colore.values().length) return;
            Player p = (Player) e.getWhoClicked();
            Colore c = Colore.values()[slot];
            getConfig().set("colori." + p.getUniqueId(), c.name());
            saveConfig();
            p.sendMessage("Il tuo colore è " + c.nome + ". Puoi cambiarlo con /colore.");
            getServer().getScheduler().runTask(this, () -> p.closeInventory());
            return;
        }
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Player p = (Player) e.getWhoClicked();
        int scelta = switch (e.getSlot()) { case 2 -> 0; case 4 -> 1; case 6 -> 2; default -> -1; };
        if (scelta < 0 || (m.passo == 4 && scelta == 1)) return;
        // l'inventario si cambia al tick successivo
        getServer().getScheduler().runTask(this, () -> avanti(p, m, scelta));
    }

    @EventHandler
    public void onTrascina(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof Menu || h instanceof MenuColore) e.setCancelled(true);
    }

    private void avanti(Player p, Menu m, int scelta) {
        if (p.getOpenInventory().getTopInventory() != m.inv) return; // doppio clic
        switch (m.passo) {
            case 1 -> m.condizione = Condizione.values()[scelta];
            case 2 -> m.punizione = Punizione.values()[scelta];
            case 3 -> m.minuti = new int[]{10, 60, 0}[scelta];
            default -> {
                p.closeInventory();
                Player proponente = getServer().getPlayer(m.proponente);
                if (scelta == 0) {
                    long scadenza = m.minuti == 0 ? 0 : System.currentTimeMillis() + m.minuti * 60_000L;
                    Patto patto = new Patto(m.vincolato, m.protetto, m.nomeProtetto, m.condizione, m.punizione, scadenza);
                    patti.add(patto);
                    salva();
                    p.sendMessage("Patto stretto: " + patto.testo());
                    if (proponente != null) {
                        proponente.sendMessage(p.getName() + " ha accettato il patto.");
                        Color a = colore(proponente.getUniqueId()), b = colore(p.getUniqueId());
                        onda(p.getLocation(), a, b);
                        // se sono lontani, l'onda parte anche dal proponente
                        if (!proponente.getWorld().equals(p.getWorld())
                                || proponente.getLocation().distanceSquared(p.getLocation()) > 144)
                            onda(proponente.getLocation(), a, b);
                    }
                } else if (proponente != null) {
                    proponente.sendMessage(p.getName() + " ha rifiutato il patto.");
                }
                return;
            }
        }
        m.passo++;
        if (m.passo < 4) {
            apri(p, m);
            return;
        }
        p.closeInventory();
        Player vincolato = getServer().getPlayer(m.vincolato);
        if (vincolato == null) {
            p.sendMessage("Il giocatore è uscito.");
            return;
        }
        p.sendMessage("Proposta inviata a " + vincolato.getName());
        apri(vincolato, m);
    }

    /** Se il giocatore ha violato un patto, lo punisce e il patto si chiude. */
    private void controlla(Player p, Condizione condizione, UUID bersaglio) {
        long ora = System.currentTimeMillis();
        boolean cambiato = patti.removeIf(x -> x.scadenza() != 0 && x.scadenza() < ora);
        Patto violato = patti.stream()
                .filter(x -> x.vincolato().equals(p.getUniqueId()) && x.condizione() == condizione
                        && (bersaglio == null || x.protetto().equals(bersaglio)))
                .findFirst().orElse(null);
        if (violato != null) {
            patti.remove(violato);
            cambiato = true;
        }
        if (cambiato) salva();
        if (violato == null) return;
        // al tick successivo, per non interferire con l'evento in corso
        getServer().getScheduler().runTask(this, () -> punisci(p, violato));
    }

    private void punisci(Player p, Patto patto) {
        getServer().broadcast(Component.text(p.getName() + " ha infranto il patto: " + patto.testo(), NamedTextColor.RED));
        switch (patto.punizione()) {
            case MORTE -> p.setHealth(0);
            case FULMINE -> {
                p.getWorld().strikeLightningEffect(p.getLocation());
                p.damage(10);
            }
            case MALEDIZIONE -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 2400, 2));
                p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 2400, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 200, 0));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onColpo(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player vittima)) return;
        Entity autore = e.getDamager();
        if (autore instanceof Projectile pr && pr.getShooter() instanceof Player tiratore) autore = tiratore;
        if (autore instanceof Player p) controlla(p, Condizione.TOCCARE, vittima.getUniqueId());
    }

    @EventHandler
    public void onTocco(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof Player altro)
            controlla(e.getPlayer(), Condizione.TOCCARE, altro.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMovimento(PlayerMoveEvent e) {
        if (!e.hasChangedBlock()) return;
        Player p = e.getPlayer();
        for (Patto x : List.copyOf(patti)) {
            if (x.condizione() != Condizione.AVVICINARSI || !x.vincolato().equals(p.getUniqueId())) continue;
            Player altro = getServer().getPlayer(x.protetto());
            if (altro == null || !altro.getWorld().equals(e.getTo().getWorld())) continue;
            double dopo = e.getTo().distanceSquared(altro.getLocation());
            // conta solo se è il vincolato ad avvicinarsi
            if (dopo <= 64 && dopo < e.getFrom().distanceSquared(altro.getLocation()))
                controlla(p, Condizione.AVVICINARSI, x.protetto());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onScavo(BlockBreakEvent e) {
        Material t = e.getBlock().getType();
        if (t == Material.DIAMOND_ORE || t == Material.DEEPSLATE_DIAMOND_ORE)
            controlla(e.getPlayer(), Condizione.DIAMANTI, null);
    }

    private void salva() {
        getConfig().set("patti", patti.stream().map(x -> String.join(";", x.vincolato().toString(),
                x.protetto().toString(), x.nomeProtetto(), x.condizione().name(), x.punizione().name(),
                Long.toString(x.scadenza()))).toList());
        saveConfig();
    }

    private void carica() {
        for (String riga : getConfig().getStringList("patti")) {
            String[] c = riga.split(";");
            patti.add(new Patto(UUID.fromString(c[0]), UUID.fromString(c[1]), c[2],
                    Condizione.valueOf(c[3]), Punizione.valueOf(c[4]), Long.parseLong(c[5])));
        }
    }
}
