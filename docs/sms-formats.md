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

## Ignored
- OTP / verification codes, failed or declined transactions.
- Any "money" SMS from an ordinary phone number (could be a scam).
