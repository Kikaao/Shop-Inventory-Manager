# Shop Inventory Manager

An offline Windows desktop app for a small shop: stock, supplier and customer invoices, sales and daily takings in one place.

It was made for a motorcycle spare parts shop, to replace an old Windows XP program. The app calls itself **MotoBro** and its screens are in Greek. Everything runs on one computer: no internet, no account, no cloud.

![Parts list](docs/parts.png)

## What it does

| Page | What it's for |
|---|---|
| **Ανταλλακτικά** (Parts) | Code, name, category, motorcycle models, stock, buying / retail / wholesale price, VAT rate, supplier, shelf |
| **Χαμηλό στοκ** (Low stock) | Parts that reached their own limit, listed by supplier with how many to order, the supplier's code and the last price paid. Tick some and a new invoice is prepared with them |
| **Προμηθευτές** (Suppliers) | Invoices, payments and what you owe. Also shop expenses such as electricity, water and rent, without parts or stock |
| **Πελάτες** (Customers) | Invoices, payments and what they owe you, with retail or wholesale prices per customer |
| **Πωλήσεις** (Sales) | Every sale: cash, card or on credit, with a lower total when you give a discount. Returns and cancellations put the items back in stock |
| **Ανάλυση** (Analysis) | Money in, expenses, sales on credit, VAT and profit for any period, best selling parts and best paying customers |
| **Αντίγραφο** (Backup) | Automatic backup at the start and every hour, and backups by hand to a folder or USB |

Everything is connected. One purchase on a customer's invoice changes the stock, the customer's debt and the sales together.

- **Payments** close the oldest invoice first, or the one you choose. An invoice can also be marked unpaid, paid or partly paid from its own page.
- **VAT** has its own rate on each part. Invoices and sales have a switch to add it, and the rate can be changed on a single line.
- **No mouse needed.** Arrows, Enter and Esc move around. F1 shows all the keys, F2 goes to the search, F3 starts a new sale and F9 saves.
- **Light or dark** theme, from the settings.

It also expects everyday mistakes: codes typed with the keyboard in the wrong language (`ΛΑΔ-1040` finds `LAD-1040`), double clicks, wrong years and extra zeros in a payment. It warns when something sells below what it cost.

| | |
|---|---|
| ![Customer page](docs/customer.png) | ![Invoice](docs/invoice.png) |
| ![Analysis](docs/analysis.png) | |

The names and numbers in the pictures are made up.

> **Not legal invoices.** The invoices in the app are the shop's own records. It doesn't issue receipts and doesn't send anything to myDATA (AADE).

## Run it on a new computer

You need Windows 10 or 11, [Git](https://git-scm.com/download/win) and **JDK 21** ([Microsoft](https://learn.microsoft.com/java/openjdk/download#openjdk-21) or [Temurin](https://adoptium.net/temurin/releases/?version=21)). The first run needs internet to download the libraries.

```powershell
git clone https://github.com/Kikaao/Shop-Inventory-Manager.git
cd Shop-Inventory-Manager
.\gradlew.bat run
```

To look around with example data, open the settings (gear, bottom left) and press **Φόρτωση δοκιμαστικών δεδομένων**. Do this only on an empty app, because the examples stay mixed with your own data.

### Make an installer

```powershell
.\gradlew.bat packageMsi
```

The installer is created in `build\compose\binaries\main\msi\`. The computer you install it on doesn't need Java or Git.

## Your data

The data is **not** in this repository. It lives in one file:

```
%APPDATA%\MotoBro\motobro.db
```

### Backups

Automatic backups go to `Documents\MotoBro`, unless you choose another folder in **Αντίγραφο**. The newest one of each day is kept, for the last 30 days. Backups made by hand are never deleted.

A backup on the same computer doesn't help if the disk breaks, so keep one on a USB stick too.

### If something goes wrong

Errors are written in `errors.txt`, next to the data file. If the app can't open the data at all, it offers to restore a backup.

### Move the data to another computer

1. On the old computer, open **Αντίγραφο** and make a backup to a USB stick.
2. On the new computer, open the app once and close it.
3. Open `%APPDATA%\MotoBro` and delete `motobro.db`, plus `motobro.db-wal` and `motobro.db-shm` if they are there. **If the new computer already has real data in the app, keep a copy of it first.**
4. Copy the backup there and rename it to `motobro.db`.
5. Open the app.

## For developers

Kotlin 2.2, Compose Multiplatform for Desktop, Exposed and SQLite.

| Folder | Contents |
|---|---|
| `src/main/kotlin/gr/motobro/Main.kt` | Window, navigation and wiring |
| `src/main/kotlin/gr/motobro/data` | Tables, repositories and calculations |
| `src/main/kotlin/gr/motobro/ui` | Screens and view models |

What changed lately is listed in [CHANGELOG.md](CHANGELOG.md) (in Greek).
