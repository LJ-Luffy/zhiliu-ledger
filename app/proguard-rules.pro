# These enum names form part of the on-disk ledger and archive format.
-keep enum dev.shisui.ledger.Kind { *; }
# The notification component name is also stored by the operating system.
-keepnames class dev.shisui.ledger.PaymentListener
-keepnames class dev.shisui.ledger.MainActivity
-keepnames class dev.shisui.ledger.EveningReceiver
