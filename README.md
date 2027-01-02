# Ratio Vitae

**Your money and your health, in one app, on your phone - and nowhere else.**

Ratio Vitae ("the reckoning of a life") is a budgeting app and a medication
tracker in one. It started as one person's own app, built to replace a money
manager and a pile of spreadsheets, and this is that same app with every
feature - and none of the data. It starts as a **blank slate**: you add your
own accounts, categories, bills, cards, investments and medications, and it
becomes yours.

- **Free**, no ads, no account, no sign-in.
- **Almost no internet.** The only thing it ever looks up is share prices over time for the
  investments you hold (Yahoo Finance's daily closes) - only the ticker name goes out. Nothing
  about you is sent anywhere. (If you link your phone and your tablet, those two talk to each
  other - on your own Wi-Fi, with their own key, and nobody else.)
- **Your data is plain files you own** - simple csv files in a folder called
  `Ratio Vitae` on your phone. Open them in any spreadsheet, back them up,
  sync them, move them to a new phone.

## A quick tour

Five pages - swipe between them.

**Budget**
- **What you have now** - your main account, big, and three figures under it
  that add up: now + *still to come* - *still to pay* = **after the bills**.
  Cash and your other accounts sit below. The **ring** is the money coming in,
  a colour for each place it comes from; the arc outside is what is left in
  your main account.
- **By day** - every bill still to pay on its day and what your account will
  have after each one. It ends on the same *after the bills* figure as the top,
  and your **lowest point** before the next payday is there too.
- The **+** button: I spent, Money in, Move money between accounts, a card
  purchase, a card payment, cash, money you borrowed, your overdraft cover or
  credit line. Several items with their own tax, groceries and takeout,
  "same as last time".
- Tap any line to pay it, move its date (**Set date** - it stays unpaid), change it or take it off. Tap a past entry to
  delete it or mark it "not out yet". A later date = a transaction still to
  come.
- A new month: one tap carries your balance, income and fixed and monthly
  bills over, unpaid.
- **Make the list yours**: **Edit list** moves rows up or down or hides them,
  and **+ Add** makes a **goal** (with a target), a **savings pot**,
  **Roundups** (every purchase rounds up to the next $1, $2, $5 or $10 - on and
  off when you like, added in one tap) or a new **category**.
- Cash back and interest totals, and a **PDF of the month**.
- **Gem tiers**: every amount has a gem and a colour, from Cashmere Sapphire
  down to Black Onyx, with a table at the bottom that shows where you are.

**Stats** - your own categories and subcategories (with icons), spending by
month, quarter or year as rings and bars, and a search.

**Credit** - your credit scores (Equifax and TransUnion) over time, on a gauge
that melts from red to purple, every card
and loan with its rate, minimum and due date, each loan payment split into
principal and interest, payoff dates at your current payments, which debt to
pay first, and buy now / pay later plans - each plan its own row, with its
payments written into your months by themselves. **Rename** any loan or plan
to what it was for; its payments and its history stay with it. **Payment plan** works out an
even payment for all your cards, one step at a time, and those same amounts
are buttons when you pay a card: the minimum, then a little more each time.
**Spending** under each card, in that card's own colour, opens everything that
went on it this pay period - by place or by day, and back through the months.
**Paid off** keeps a list
of every debt you finished. The **Debt PDF** has it all: cards, loans, plans,
what went on each card and a month-by-month count.

**Invest** - any investment account (TFSA, RRSP, FHSA, crypto, anything) with
its value over time, a PDF for each one, goals with a target and a date, and
your net worth (and a line of it over time). Own shares? List them in
`holdings.csv` and each one shows with its price. Bought or sold some? Open
it and tap **+ Bought** or **- Sold**: the shares, the cash, the dividends and
what they cost you all follow, and one Undo takes it back.

**Health** - your medications in **groups** - morning and night, plus your own
(afternoon, with lunch, bedtime - any name, day, night or any time) - each with one-tap
*Take all*, half tablets, **change a dose** any time (the Take buttons follow it), injections every N days, **courses** (start a medication
for so many days, or keep one on standby and start it when you need it), what is left in each
bottle and when to order, refills and their cost, recounts for a dropped
pill; weight, blood pressure and pulse, temperature (°C, °F or K), a food
stock counter, **your own notes** (what happened, any day and hour), and a
**Health PDF** for your doctor.

**Also**
- **Three home-screen widgets**, all scrolling, and they keep up by themselves:
  *Money* (what your main account has now, still to come, still to pay, the four
  quick buttons, the next bill, after the bills, your credit scores with
  + New score),
  *Pills* (every group with a big Take button, blood pressure, heart rate,
  temperature, what to order) and *Investments* (the total and its line over
  time, every holding - and each copy shows the account you pick, so put one
  copy per account on your home screen if you like).
- **Notifications**: bills the day before, a daily pills reminder, and a note
  each time a group is logged.
- **Your phone and your tablet, the same**: at the bottom of Budget, tap
  **Link** on both, check that they show the same six numbers, and that's it.
  From then on they keep each other the same whenever they're on the same
  Wi-Fi - an entry made on one shows on the other, and money moved on both is
  counted once each. One phone and one tablet. If a sync app already carries
  the `Ratio Vitae` folder, use that or the link - not both.
- **Sideways**: on a wide screen held sideways the pages go two columns.
- **Refresh**: a button top right reloads everything (it fades once you scroll).
- **Read it for me**: a photo or screenshot of a receipt fills in the
  purchase; a card statement (PDF - Triangle, BMO, Capital One, Simplii) or
  a screenshot of a loan's app fills in that card or loan; share a file to
  Ratio Vitae or open it with Ratio Vitae.

## Install

1. Download `RatioVitae-<version>.apk` from the
   [Releases](../../releases/latest) page on your Android phone (Android 8 or
   newer).
2. Open it. Android asks to allow installing from your browser or Files app -
   allow it, go back, tap **Install**.
3. Open Ratio Vitae. It asks for **All files access** - this is only so it can
   keep its files in the `Ratio Vitae` folder where you can see them. Allow it.
4. The Budget page says **Welcome**: type your main account, what it has now,
   and (if you like) your pay. Everything else you add as you go with **+**.

Updates: download the newer APK and install it over the old one - your files
stay where they are.

## Your files

Everything lives in `Ratio Vitae/` on your phone's storage, one csv per kind
of thing - `budget_log.csv`, `cards.csv`, `categories.csv`, `pills_log.csv`,
`pills_taken.csv`, `investments.csv` and so on. The app makes them (empty,
just their column names) the first time it opens, adds rows as you use it,
and never deletes a file. They are yours: copy the folder to back it up.

## Building it yourself

The app is one web page (`assets/index.html` - HTML, CSS and plain
JavaScript) inside a small Android shell (`src/`, Java). GitHub builds the APK
on every version tag (`.github/workflows/release.yml`, `tools/build-ci.sh`);
on any Linux PC with the Android SDK, `bash tools/build-ci.sh` does the same.

## Licence

GPL-3.0 - see `LICENSE`. Inside the app: the Inter font (SIL Open Font
License), pdf.js and Tesseract (Apache 2.0) - their licences are in
`assets/`.

Made by Emordnilap67.
