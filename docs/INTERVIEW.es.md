# LedgerBridge — guía de defensa técnica

**Por qué un monolito modular:** para que saldo, movimiento y auditoría se confirmen en una única transacción ACID. No separaría ese núcleo en microservicios sin una necesidad y un diseño de consistencia claros.

**Por qué centavos enteros:** los números de punto flotante no representan con exactitud todos los importes decimales. Trabajamos en unidades menores de USD, y validamos su rango.

**Qué significa doble partida:** un asiento tiene dos movimientos de igual importe y signo opuesto. El depósito carga la cuenta compensadora ficticia y aumenta el saldo del cliente. La transferencia reduce el saldo del emisor y aumenta el del receptor.

**Qué significa idempotencia:** para que reintentar un request por un timeout no descuente dinero dos veces. Guardamos una clave única por actor/workspace y la huella del request. Si coincide se devuelve el asiento previo; si cambió el importe o destino, se responde 409.

**Qué pasa si llegan dos transferencias a la vez:** en esta versión demo, un lock en PostgreSQL serializa las escrituras del workspace; la actualización del saldo también exige fondos suficientes. Ambas operaciones no pueden gastar el mismo saldo simultáneamente. Un diseño de producción usaría un bloqueo más granular.

**KYC y autorización:** referencias ficticias, decisión del reviewer, versiones para detectar ediciones concurrentes, autorización server-side y aislamiento de workspace. No hay verificación documental ni fondos reales.

**Qué falta para producción:** integración real con proveedores, compliance, escalado y control de abusos, observabilidad, recuperación, auditoría externa, controles de base de datos, entre otros. No atribuirse esta experiencia como bancaria real: el proyecto es una práctica original asistida por IA.
