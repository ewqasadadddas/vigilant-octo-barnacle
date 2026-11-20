package fun.applecube.core.module.economy;

import fun.applecube.core.AppleCorePlugin;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

// Public on purpose: plugins that call the Vault provider reflectively through getClass() (AppleAuction does)
// get IllegalAccessException from a package-private class, even for its public methods.
public final class AppleEconomy implements Economy {
    private static final String NO_BANKS = "AppleCore has no bank support";
    private final AppleCorePlugin plugin;
    private final BalanceStore store;

    AppleEconomy(AppleCorePlugin plugin, BalanceStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    private OfflinePlayer byName(String name) {
        UUID id = this.store.byName(name);
        if (id != null) {
            return Bukkit.getOfflinePlayer(id);
        } else {
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
            return cached != null ? cached : Bukkit.getOfflinePlayer(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)));
        }
    }

    private EconomyResponse result(boolean ok, double amount, OfflinePlayer player, String error) {
        return new EconomyResponse(amount, this.store.balance(player), ok ? ResponseType.SUCCESS : ResponseType.FAILURE, ok ? null : error);
    }

    public boolean isEnabled() {
        return this.plugin.isEnabled();
    }

    public String getName() {
        return "AppleCore";
    }

    public boolean hasBankSupport() {
        return false;
    }

    public int fractionalDigits() {
        return 2;
    }

    public String format(double amount) {
        return this.plugin.hooks().economy().format(amount);
    }

    public String currencyNamePlural() {
        return this.plugin.getConfig().getString("economy.currency-plural", "монет");
    }

    public String currencyNameSingular() {
        return this.plugin.getConfig().getString("economy.currency-singular", "монета");
    }

    public boolean hasAccount(OfflinePlayer player) {
        return this.store.hasAccount(player.getUniqueId());
    }

    public boolean hasAccount(String playerName) {
        return this.hasAccount(this.byName(playerName));
    }

    public boolean hasAccount(String playerName, String worldName) {
        return this.hasAccount(playerName);
    }

    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return this.hasAccount(player);
    }

    public double getBalance(OfflinePlayer player) {
        return this.store.balance(player);
    }

    public double getBalance(String playerName) {
        return this.getBalance(this.byName(playerName));
    }

    public double getBalance(String playerName, String world) {
        return this.getBalance(playerName);
    }

    public double getBalance(OfflinePlayer player, String world) {
        return this.getBalance(player);
    }

    public boolean has(OfflinePlayer player, double amount) {
        return this.store.balance(player) + 1.0E-9 >= amount;
    }

    public boolean has(String playerName, double amount) {
        return this.has(this.byName(playerName), amount);
    }

    public boolean has(String playerName, String worldName, double amount) {
        return this.has(playerName, amount);
    }

    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return this.has(player, amount);
    }

    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return amount < 0.0
            ? this.result(false, amount, player, "Cannot withdraw a negative amount")
            : this.result(this.store.withdraw(player, amount), amount, player, "Insufficient funds");
    }

    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return this.withdrawPlayer(this.byName(playerName), amount);
    }

    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return this.withdrawPlayer(playerName, amount);
    }

    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return this.withdrawPlayer(player, amount);
    }

    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return amount < 0.0
            ? this.result(false, amount, player, "Cannot deposit a negative amount")
            : this.result(this.store.deposit(player, amount), amount, player, "Deposit failed");
    }

    public EconomyResponse depositPlayer(String playerName, double amount) {
        return this.depositPlayer(this.byName(playerName), amount);
    }

    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return this.depositPlayer(playerName, amount);
    }

    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return this.depositPlayer(player, amount);
    }

    private static EconomyResponse noBanks() {
        return new EconomyResponse(0.0, 0.0, ResponseType.NOT_IMPLEMENTED, "AppleCore has no bank support");
    }

    public EconomyResponse createBank(String name, String player) {
        return noBanks();
    }

    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return noBanks();
    }

    public EconomyResponse deleteBank(String name) {
        return noBanks();
    }

    public EconomyResponse bankBalance(String name) {
        return noBanks();
    }

    public EconomyResponse bankHas(String name, double amount) {
        return noBanks();
    }

    public EconomyResponse bankWithdraw(String name, double amount) {
        return noBanks();
    }

    public EconomyResponse bankDeposit(String name, double amount) {
        return noBanks();
    }

    public EconomyResponse isBankOwner(String name, String playerName) {
        return noBanks();
    }

    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return noBanks();
    }

    public EconomyResponse isBankMember(String name, String playerName) {
        return noBanks();
    }

    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return noBanks();
    }

    public List<String> getBanks() {
        return List.of();
    }

    public boolean createPlayerAccount(OfflinePlayer player) {
        this.store.create(player);
        return true;
    }

    public boolean createPlayerAccount(String playerName) {
        return this.createPlayerAccount(this.byName(playerName));
    }

    public boolean createPlayerAccount(String playerName, String worldName) {
        return this.createPlayerAccount(playerName);
    }

    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return this.createPlayerAccount(player);
    }
}
