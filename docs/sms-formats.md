# SMS formats

Anonymised samples the parser must understand. **Never paste real numbers, names, or account numbers.**
Each sample here must have a matching test in `app/src/test/java/com/moneymanager/app/sms/SmsParserTest.kt`.

The samples below are *assumed* formats written from common patterns. Replace them with real
(anonymised) messages from your phone as soon as possible: wording differs between wallets and banks.

## bKash (sender: `bKash`)
| Type | Sample |
|---|---|
| Received | `You have received Tk 500.00 from 01711000000. Fee Tk 0.00. Balance Tk 1,250.50. TrxID BLC1AB2CD3 at 12/12/2026 10:15` |
| Send Money | `Send Money Tk 300.00 to 01811000000 successful. Ref 1. Fee Tk 5.00. Balance Tk 945.50. TrxID BLC2EF3GH4 at 12/12/2026 11:00` |
| Cash Out | `Cash Out Tk 1,000.00 to 01911000000 successful. Fee Tk 18.50. Balance Tk 2,000.00. TrxID BLC3IJ4KL5 at 12/12/2026 12:00` |
| Payment | `Payment Tk 250.00 to 01611000000 successful. Balance Tk 750.00. TrxID BLC4MN5OP6 at 12/12/2026 13:00` |
| Cash In | `Cash In Tk 2,000.00 from 01511000000 successful. Fee Tk 0.00. Balance Tk 3,000.00. TrxID BLC5QR6ST7 at 12/12/2026 14:00` |

## Nagad (sender: `NAGAD`)
| Type | Sample |
|---|---|
| Received | `Money Received. Amount: Tk 700.00 Sender: 01711000000 Ref: rent TxnID: 7A1B2C3D Balance: Tk 1,700.00 12/12/2026 10:00` |

## Banks (alphanumeric sender containing a bank name)
| Type | Sample |
|---|---|
| Debit | `Your A/C XXXX1234 has been debited by BDT 5,000.00 on 12-Dec-2026. Avl Bal BDT 20,000.00` |
| Credit | `Your A/C XXXX1234 has been credited with BDT 10,000.00 on 12-Dec-2026. Avl Bal BDT 30,000.00` |

| Credit, amount first | `5,000.00 BDT deposited to A/C ***5678 on 12/12/2026. Current Balance 9,000.00 BDT` |
| POS debit, short "Bal" | `A/C ***1111 debited BDT 700.00 for POS purchase. Bal BDT 2,300.00` |

Built-in bank list with sender IDs: `sms/Banks.kt` (state, Islamic, private banks, wallets, finance companies).

## Islami Bank (sends from an ordinary mobile number, read only once the person tracks it)
| Type | Sample |
|---|---|
| ATM/credit | `Dear Customer ATM Tk 200 has been credited to A/C123**00011111 Balance Tk.201.87 Islami Bank Help:01711000000` |
| Credit (`IBBL`) | `Dear Customer, Your A/C No. 2050****1234 has been credited by BDT 5,000.00 on 13-12-2026 10:15. Avl Bal: BDT 12,345.67. Islami Bank` |

## CellFin (sender: `CellFin`)
| Type | Sample |
|---|---|
| Received | `You have received Tk 1,200.00 from 01711000000 in your CellFin account. Balance Tk 3,450.50. TrxID CF12AB34CD` |
| Received (from the Islami Bank number, multi-line) | `CellFin` / `Received: 50.00` / `From: 20501234500011111` / `To CellFin: 01711000000` / `TrxId: 9626121400001111 @14/12/2026 12:46 AM` |

The multi-line one is real wording (numbers made up). It has no "Tk", so the amount is read from the
`Received:` label; the first line names the wallet, so it is saved under CellFin even though it comes
from the bank's tracked number. The same number also sends the ATM/account credit above, which goes to
the Islami Bank account: two accounts from one sender, whether the number was tracked as "Islami Bank"
or as "CellFin" (`SmsParser.trustedSource`; older transactions are re-filed by `Db.refileTracked`).

The IBBL and CellFin wordings above are reconstructed from common formats; add real (anonymised) ones as they turn up.

## App notifications (bKash, CellFin, Nagad, Rocket apps)
Some payments are reported only by the app's own notification, with no SMS. With notification access
turned on (Settings › Bank SMS › Read payment app notifications), `sms/NotificationReader` reads
notifications posted by these packages only (`sms/AppNotices.kt`): `com.bKash.customerapp`,
`com.ibbl.cellfin`, `com.konasl.nagad`, `com.dbbl.mbs.apps.main` (plus any package containing
"bkash"/"cellfin"). The title and the longest text are joined into one body and parsed exactly like an
SMS from that sender; the transaction is saved with the sender `bKash app` / `CellFin app`.

| App | Sample (title / text) |
|---|---|
| bKash | `Money Received` / `You have received Tk 500.00 from 01711000000. Fee Tk 0.00. Balance Tk 1,250.50. TrxID BLC1AB2CD3` |
| CellFin | `CellFin` / `Received: 50.00` / `From: 20501234500011111` / `TrxId: 9626121400001111` |
| CellFin (real, 2026-12) | `CellFin to Bank Acc` / `Tk 55.75 has been debited from your CellFin ****1234 on 15 Dec 2026 at 12:03:00 AM` |
| bKash (real, 2026-12) | `Send Money` / `11:57pm 14/12/2026` — no amount: nothing to read, the bKash SMS carries the details |

The first two rows are modelled on the SMS wording; the "real" rows are seen on a phone (anonymised).
Some phones (Infinix/XOS) keep notification access "on" but stop delivering notifications after an app
update or a battery-saver kill; `NotificationReader.rebind` asks Android to reconnect on app open, on
boot/update and when the reader is disconnected.
The same payment often arrives as SMS **and** notification: the `(source, TrxID)` index removes the
copy; when one of the two has no TrxID, `Db.hasTwin` skips a same-account, same-amount, same-direction
entry from the other channel within 10 minutes. Unread app notifications go to Review only if they look
like a receipt (TrxID, balance or a money word), so adverts are not kept.

## Ignored
- OTP / verification codes, failed or declined transactions.
- Promotions (cashback, offer, discount…) unless the message also has a balance or TrxID.
- Any "money" SMS from an ordinary phone number (could be a scam), **unless the person tracks that
  number** on *Find bank SMS* (some banks, such as Islami Bank, send from numbers; the app warns first).
