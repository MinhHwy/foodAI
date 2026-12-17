const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../..');
const sql = fs.readFileSync(path.join(root, 'database/FoodAI_Consolidated_Database.sql'), 'utf8');
const tables = new Map([...sql.matchAll(/CREATE TABLE (\w+)\s*\(([\s\S]*?)\) ENGINE=InnoDB;/g)].map(m => [m[1], m[2]]));
const initSql = fs.readFileSync(path.join(root, 'database/init/01_schema.sql'), 'utf8');
const initTables = new Map([...initSql.matchAll(/CREATE TABLE `?(\w+)`?\s*\(([\s\S]*?)\) ENGINE=[^;]+;/g)].map(m => [m[1], m[2]]));

test('clean 27-table init schema declares every explicitly mapped JPA entity column', () => {
    const directory = path.join(root, 'backend/src/main/java/com/foodai/backend/entity');
    let entities = 0, columns = 0;
    for (const name of fs.readdirSync(directory).filter(n => n.endsWith('.java'))) {
        const source = fs.readFileSync(path.join(directory, name), 'utf8');
        const table = source.match(/@Table\(name\s*=\s*"([^"]+)"/);
        if (!table) continue;
        entities++;
        assert.ok(initTables.has(table[1]), `Missing table ${table[1]} in database/init/01_schema.sql`);
        for (const match of source.matchAll(/@(?:Column|JoinColumn)\(name\s*=\s*"([^"]+)"/g)) {
            columns++;
            assert.match(initTables.get(table[1]), new RegExp(`^\\s*\`?${match[1]}\`?\\s+`, 'm'), `${name}: missing ${match[1]}`);
        }
    }
    assert.equal(initTables.size, 27);
    assert.ok(entities >= 22);
    assert.ok(columns >= 210);
});

test('baseline isolates fresh staging and publishes no placeholder food/user seed', () => {
    const statements = sql.replace(/--[^\n]*/g, '');
    assert.match(statements, /CREATE DATABASE foodai_staging\s/);
    assert.doesNotMatch(statements, /CREATE DATABASE IF NOT EXISTS|\bUSE foodai\s*;/i);
    assert.doesNotMatch(statements, /(?:^|;)\s*(?:DROP|TRUNCATE|DELETE|INSERT|UPDATE)\b/i);
    assert.match(tables.get('diary_items'), /nutrition_snapshot JSON NULL/);
    assert.match(tables.get('foods'), /nutrition_status ENUM\('PENDING','AVAILABLE'\) NOT NULL/);
    for (const column of ['calories_kcal', 'protein_g', 'carbs_g', 'fat_g'])
        assert.match(tables.get('diary_items'), new RegExp(`${column} DECIMAL\\(10,2\\) NULL`));
    assert.match(tables.get('foods'), /chk_foods_nutrition_status/);
    assert.match(tables.get('diary_items'), /chk_diary_nutrition_complete/);
    assert.match(tables.get('recognition_items'), /bbox_x \+ bbox_width \/ 2 <= 1/);
});

test('pending catalog preserves all 20 class IDs without fabricated approvals/nutrition', () => {
    const catalog = JSON.parse(fs.readFileSync(path.join(root, 'database/catalog/catalog-input.pending.json'), 'utf8'));
    const labels = 'banh_bao banh_can banh_cuon banh_khot banh_mi banh_xeo bun_bo bun_cha ca_chien chao_long com_ga com_tam ga_nuong ga_ran goi_cuon mi_quang nem_nuong pho_bo thit_kho_trung xoi_man'.split(' ');
    assert.equal(catalog.length, labels.length);
    catalog.forEach((item, index) => {
        assert.equal(item.class_id, index); assert.equal(item.label, labels[index]);
        for (const field of ['name_vi', 'scope_evidence', 'calories_per_100g_kcal', 'protein_per_100g_g', 'carbs_per_100g_g', 'fat_per_100g_g'])
            assert.equal(item[field], null, `${item.label}: unapproved ${field}`);
    });
});
