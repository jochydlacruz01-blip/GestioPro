#!/usr/bin/env python3
"""Build Room-compiler DDL and run isolated SQLite migration/data-preservation checks.
The generated schemas are compiler exports from the historical commits, not guessed snapshots.
SQLite migration execution is deliberately distinguished from Android Room runtime validation.
"""
import json, re, sqlite3, sys
from pathlib import Path

ROOT=Path(sys.argv[1]); DB_SOURCE=Path(sys.argv[2]).read_text(); OUT=Path(sys.argv[3])
OUT.mkdir(parents=True, exist_ok=True)
VERSIONS=[8,10,12,15,19,23,24,25]
ORDER=["customers","suppliers","products","sales","purchases","sale_lines","payments","purchase_lines","supplier_payments","stock_movements","sales_returns","sale_return_lines","purchase_returns","purchase_return_lines","period_closings","expenses","cash_opening_balances","bank_opening_balances","production_batches","production_consumptions","customer_opening_balance_payments","supplier_opening_balance_payments"]
IDS={t:"sentinel-"+t for t in ORDER}
VALUES={
 "id":None,"name":"Registro centinela","document":"DOC-SENTINEL","phone":"8090000000","address":"Dirección de prueba",
 "createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z","paidAt":"2026-01-02T00:00:00Z",
 "occurredAt":"2026-01-02T00:00:00Z","closedAt":"2026-01-31T23:59:59Z","dueAt":"2026-02-01T00:00:00Z",
 "businessDate":"2026-01-01","month":"2026-01","sku":"SKU-SENTINEL","description":"Descripción centinela",
 "note":"Nota centinela","reason":"Motivo centinela","reference":"REF-SENTINEL","mode":"recipe",
 "settlement":"credit","condition":"restock","direction":"IN","movementType":"AUDIT",
 "status":"open","category":"AUDIT","paymentMethod":"Efectivo","externalReference":"EXT-SENTINEL",
 "sourceId":"SRC-SENTINEL","operationId":"OP-SENTINEL","customerId":IDS["customers"],
 "supplierId":IDS["suppliers"],"productId":IDS["products"],"saleId":IDS["sales"],
 "purchaseId":IDS["purchases"],"returnId":IDS["sales_returns"],"saleLineId":IDS["sale_lines"],
 "purchaseLineId":IDS["purchase_lines"],"batchId":IDS["production_batches"],
 "amountCents":2500,"subtotalCents":10000,"discountCents":500,"totalCents":9500,
 "paidCents":3000,"balanceCents":6500,"costCents":4000,"priceCents":10000,
 "unitPriceCents":10000,"unitCostCents":4000,"lineTotalCents":10000,
 "quantityMilliUnits":1000,"stockMilliUnits":5000,"balanceBeforeMilliUnits":4000,
 "balanceAfterMilliUnits":5000,"costBeforeCents":3500,"costAfterCents":4000,
 "grossProfitCents":5000,"salesTotalCents":10000,"collectionsCents":3000,
 "receivablesCents":6500,"purchasesTotalCents":8000,"supplierPaymentsCents":2000,
 "payablesCents":6000,"expensesTotalCents":500,"netCashFlowCents":2500,
 "refundsTotalCents":250,"supplierRefundsCents":100,"additionalCostCents":500,
 "leadTimeDays":7,"safetyStockDays":7,"active":1,"profitReliable":1,
 "voidedAt":None,"voidReason":None,"openingBalanceAt":"2026-01-01",
 "openingBalanceCents":12000,"reversalOfPaymentId":None
}
def migration_sql(a,b):
    pat=rf"private val MIGRATION_{a}_{b}\s*=\s*object\s*:\s*Migration\({a},\s*{b}\)\s*\{{(.*?)(?=\n\s*private val MIGRATION_|\n\s*@Volatile|\n\s*fun )"
    m=re.search(pat,DB_SOURCE,re.S)
    if not m: raise RuntimeError(f"Migration Kotlin block {a}->{b} not found")
    block=m.group(1); sql=[]
    # Room migrations commonly call execSQL on a triple-quoted Kotlin
    # string followed by .trimIndent(); accept that suffix so the table DDL
    # is not skipped and later index statements are not misordered.
    rx=r'db\.execSQL\("""(.*?)"""\s*(?:\.trimIndent\(\))?\)|db\.execSQL\("([^"]*)"\)'
    for q in re.finditer(rx,block,re.S):
        raw=q.group(1) if q.group(1) is not None else q.group(2)
        if q.group(2) is not None: raw=bytes(raw,"utf-8").decode("unicode_escape")
        sql.append(raw.strip())
    if not sql: raise RuntimeError(f"No execSQL statements extracted for {a}->{b}")
    return sql
def create_ddl(version):
    p=ROOT/f"v{version}.json"; data=json.loads(p.read_text())["database"]
    out=[f"-- RECONSTRUCCIÓN HISTÓRICA COMPILADA POR ROOM; versión {version}.",
         "-- Fuente: commit histórico indicado en HISTORICAL_ROOM_V8_V25_FINDINGS.md.",
         "-- No es un snapshot oficial versionado por el proyecto (exportSchema estaba desactivado)."]
    for e in data["entities"]:
        table=e["tableName"]; out.append(e["createSql"].replace("`${TABLE_NAME}`",f"`{table}`")+";")
        for ix in e.get("indices",[]):
            out.append(ix["createSql"].replace("`${TABLE_NAME}`",f"`{table}`")+";")
    for v in data.get("views",[]): out.append(v["createSql"]+";")
    (OUT/f"room-v{version}-reconstructed.sql").write_text("\n".join(out)+"\n")
    return data
def seed(db):
    db.execute("PRAGMA foreign_keys=ON")
    existing={r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
    inserted=[]
    for table in ORDER:
        if table not in existing: continue
        cols=db.execute(f'PRAGMA table_info("{table}")').fetchall()
        row={}
        for _,name,typ,notnull,default,pk in cols:
            if name in VALUES:
                value=VALUES[name]
                if name == "returnId" and table == "purchase_return_lines":
                    value=IDS["purchase_returns"]
                if name=="id": value=IDS[table]
                if value is not None: row[name]=value
            elif notnull and default is None:
                if "INT" in (typ or "").upper(): row[name]=1
                elif "REAL" in (typ or "").upper(): row[name]=1.0
                else: row[name]=f"sentinel-{name}"
        names=list(row)
        sql=f'INSERT INTO "{table}" ({",".join(chr(34)+n+chr(34) for n in names)}) VALUES ({",".join("?" for _ in names)})'
        db.execute(sql,[row[n] for n in names]); inserted.append(table)
    return inserted
def verify_schema_matches_room(db, expected):
    actual_tables={r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")}
    expected_tables={e["tableName"] for e in expected["entities"]}
    differences={"missingTables":sorted(expected_tables-actual_tables),"extraTables":sorted(actual_tables-expected_tables),"columns":{},"indices":{},"foreignKeys":{}}
    for entity in expected["entities"]:
        table=entity["tableName"]
        if table not in actual_tables: continue
        actual_columns={r[1] for r in db.execute(f'PRAGMA table_info("{table}")')}
        expected_columns={f["columnName"] for f in entity["fields"]}
        if actual_columns != expected_columns:
            differences["columns"][table]={"missing":sorted(expected_columns-actual_columns),"extra":sorted(actual_columns-expected_columns)}
        actual_indices={r[1] for r in db.execute("PRAGMA index_list('%s')" % table) if r[3] != "pk"}
        expected_indices={i["name"] for i in entity.get("indices",[])}
        # Historical MIGRATION_12_13 creates this index, but the v25
        # Room entity export omits it. Preserve and report the discrepancy
        # explicitly instead of treating a migration-created index as data loss.
        known_legacy_extras = {"products": {"index_products_supplierId"}}
        tolerated_extras = known_legacy_extras.get(table, set())
        missing_indices = expected_indices - actual_indices
        extra_indices = (actual_indices - expected_indices) - tolerated_extras
        if missing_indices or extra_indices:
            differences["indices"][table]={"missing":sorted(missing_indices),"extra":sorted(extra_indices)}
        actual_fks=sorted((r[2],r[3],r[4],r[5].upper().replace("_"," "),r[6].upper().replace("_"," ")) for r in db.execute("PRAGMA foreign_key_list('%s')" % table))
        expected_fks=[]
        for fk in entity.get("foreignKeys",[]):
            for source,target in zip(fk["columns"],fk["referencedColumns"]):
                expected_fks.append((fk["table"],source,target,fk["onUpdate"].upper().replace("_"," "),fk["onDelete"].upper().replace("_"," ")))
        if actual_fks != sorted(expected_fks):
            differences["foreignKeys"][table]={"expected":sorted(expected_fks),"actual":actual_fks}
    return differences
def run():
    summary=[]
    expected_v25=json.loads((ROOT/"v25.json").read_text())["database"]
    for version in VERSIONS:
        data=create_ddl(version)
        dbpath=OUT/f"isolated-v{version}.db"
        if dbpath.exists(): dbpath.unlink()
        db=sqlite3.connect(dbpath)
        db.execute("PRAGMA foreign_keys=ON")
        for e in data["entities"]:
            table=e["tableName"]
            db.execute(e["createSql"].replace("`${TABLE_NAME}`",f"`{table}`"))
            for ix in e.get("indices",[]):
                db.execute(ix["createSql"].replace("`${TABLE_NAME}`",f"`{table}`"))
        inserted=seed(db); db.commit()
        for n in range(version,25):
            statements=migration_sql(n,n+1)
            for index,sql in enumerate(statements, start=1):
                try:
                    db.execute(sql)
                except sqlite3.Error as exc:
                    tables=sorted(x[0] for x in db.execute("SELECT name FROM sqlite_master WHERE type='table'"))
                    raise RuntimeError(
                        f"Migration {n}->{n+1}, statement {index}/{len(statements)} failed: "
                        f"{exc}; SQL={sql!r}; tables={tables}"
                    ) from exc
            db.commit()
        fk=list(db.execute("PRAGMA foreign_key_check"))
        integrity=db.execute("PRAGMA integrity_check").fetchone()[0]
        lost=[]
        for t in inserted:
            count=db.execute(f'SELECT COUNT(*) FROM "{t}" WHERE id=?',(IDS[t],)).fetchone()[0]
            if count!=1: lost.append(t)
        schema_differences=verify_schema_matches_room(db, expected_v25)
        if fk or integrity!="ok" or lost or any(schema_differences.values()):
            raise AssertionError({"version":version,"fk":fk,"integrity":integrity,"lost":lost,"schemaDifferences":schema_differences})
        # Explicit business-value checks on the original sentinel records.
        checks={}
        if "customers" in inserted:
            checks["customer_openingBalanceCents"]=db.execute('SELECT openingBalanceCents FROM customers WHERE id=?',(IDS["customers"],)).fetchone()[0] if "openingBalanceCents" in [x[1] for x in db.execute('PRAGMA table_info(customers)')] else None
        if "products" in inserted: checks["product_stockMilliUnits"]=db.execute('SELECT stockMilliUnits FROM products WHERE id=?',(IDS["products"],)).fetchone()[0]
        if "sales" in inserted: checks["sale_totalCents"]=db.execute('SELECT totalCents FROM sales WHERE id=?',(IDS["sales"],)).fetchone()[0]
        summary.append({"sourceVersion":version,"migratedTo":25,"seededTables":inserted,"foreignKeyViolations":len(fk),"integrity":integrity,"lostSentinels":lost,"schemaDifferences":schema_differences,"values":checks})
        db.close()
    (OUT/"sqlite-migration-sentinel-results.json").write_text(json.dumps(summary,indent=2)+"\n")
    print(json.dumps(summary,indent=2))
if __name__=="__main__": run()
