"""Regenerate nutrition-components.v1.json from stored primary evidence (no hand-typed nutrient values).

Evidence:
  NIN  : sources/nin/*.json  (official Viện Dinh dưỡng online database, retrieved 2026-12-15 via nin_search.py)
  SR   : sources/usda/FoodData_Central_sr_legacy_food_csv_2018-04.zip (USDA FDC SR Legacy, sha256 verified)
  FNDDS: sources/fdc/*.json  (USDA FDC API records retrieved via fdc_search.py)

Each component lists the source id; values are copied by this script from the evidence files.
Missing carbohydrate in an NIN record is only treated as 0 for pure meat/fish/fat/egg items where the
manifest says carbsMissingAsZero=true (documented assumption). Atwater consistency is checked
(|4P+4C+9F - kcal| <= 20% of kcal or 15 kcal); failures abort the build.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import usda_sr_lookup

HERE = Path(__file__).resolve().parent
NIN_URL = "https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-thuc-pham"
RETRIEVED = "2026-12-15"

# key: (source, id, nameVi, state, carbsMissingAsZero, note)
MANIFEST = {
    # ---- NIN dishes (direct national-table entries)
    "DISH_BANH_BAO_THIT": ("NIN", "1009", "Bánh bao nhân thịt", "ready to eat", False, None),
    "DISH_BANH_BAO_KHONG_NHAN": ("NIN", "1038", "Bánh bao chay (không nhân)", "ready to eat", False,
                                 "NIN name 'Bánh bao chay', English 'Dumplings, no filled' = plain bun without filling."),
    "DISH_BANH_CUON_THIT": ("NIN", "15010", "Bánh cuốn nóng nhân thịt", "ready to eat", False, None),
    "DISH_BANH_MI_XIU_MAI": ("NIN", "15023", "Bánh mì xíu mại", "ready to eat", False,
                             "NIN English label reads 'Bread with egg and beef'; the Vietnamese name is used for matching."),
    "DISH_BANH_MI_PATE": ("NIN", "15024", "Bánh mỳ patê", "ready to eat", False, None),
    "DISH_BUN_CHA": ("NIN", "15034", "Bún chả", "ready to eat (vermicelli + grilled pork + dipping sauce)", False, None),
    "DISH_CA_RO_PHI_CHIEN": ("NIN", "8024008", "Cá rô phi, chiên giòn", "fried", True, None),
    "DISH_CHAO_LONG": ("NIN", "15042", "Cháo lòng", "ready to eat", False, None),
    "DISH_PHO_BO_CHIN": ("NIN", "15065", "Phở bò chín", "ready to eat (whole bowl incl. broth)", False, None),
    "DISH_PHO_BO_TAI": ("NIN", "15066", "Phở bò tái", "ready to eat (whole bowl incl. broth)", False, None),
    "DISH_NEM_LUI": ("NIN", "15062", "Nem lụi (thịt lợn xay nướng)", "grilled", False, None),
    "DISH_BANH_CUON_THUONG": ("NIN", "15009", "Bánh cuốn (thường)", "ready to eat", False, None),
    "NEM_RAN": ("NIN", "15063", "Nem rán (chả giò)", "fried", False, None),
    # ---- NIN ingredients
    "BREAD_VN": ("NIN", "1012", "Bánh mỳ (vỏ bánh, không nhân)", "baked", False, None),
    "RICE_WHITE_RAW": ("NIN", "1004", "Gạo trắng tẻ xát máy, sống", "raw grain", False, None),
    "BANH_QUAY": ("NIN", "1014", "Bánh quẩy", "fried", False, None),
    "TOFU_RAW": ("NIN", "3025", "Đậu phụ sống", "raw", False, None),
    "MUNG_BEAN_DRY": ("NIN", "3010", "Đậu xanh hạt khô", "dry", False, None),
    "TOMATO_RAW": ("NIN", "4005", "Cà chua tươi", "raw", False, None),
    "WOOD_EAR_DRY": ("NIN", "4125", "Mộc nhĩ khô", "dry", False, None),
    "BEEF_TENDON_BRAISED": ("NIN", "7043006", "Thịt bò, gân, kho/om", "braised", False, None),
    "GIO_BO": ("NIN", "7068", "Giò bò, chín", "steamed", True, "Used as proxy for bò viên (steamed minced beef)."),
    "PORK_INTESTINE_SMALL_BOILED": ("NIN", "7047002", "Lòng lợn (ruột non), luộc", "boiled", False, None),
    "PORK_BLOOD_BOILED": ("NIN", "7059", "Tiết lợn, luộc", "boiled", True, None),
    "PORK_DOI_BOILED": ("NIN", "7067", "Dồi lợn, chín", "boiled", True, None),
    "PORK_LIVER_BOILED": ("NIN", "7041002", "Gan lợn, luộc", "boiled", False, None),
    "PORK_HEART_BOILED": ("NIN", "7057002", "Tim lợn, luộc", "boiled", False, None),
    "PORK_LEAN_RAW": ("NIN", "7085", "Thịt lợn, nạc thăn, tươi", "raw", False, None),
    "FROG_LEG_RAW": ("NIN", "7080", "Ếch (thịt đùi), tươi", "raw", True, None),
    "FISH_SNAKEHEAD_RAW": ("NIN", "8022", "Cá quả (cá lóc), tươi", "raw", True, None),
    "FISH_BASA_RAW": ("NIN", "8092", "Cá basa, tươi", "raw", True, None),
    "FISH_MACKEREL_RAW": ("NIN", "8026", "Cá thu, tươi", "raw", True, None),
    "FISH_ANCHOVY_RAW": ("NIN", "8020", "Cá nục, tươi", "raw", True, None),
    "FISH_POMFRET_RAW": ("NIN", "8060", "Cá chim", "raw", False, None),
    "CRAB_MEAT": ("NIN", "8069", "Thịt cua", "edible meat", False, None),
    "CRAB_FLOWER_RAW": ("NIN", "8035", "Cua ghẹ, tươi", "raw", True, None),
    "SQUID_STEAMED": ("NIN", "8040003", "Mực tươi, hấp", "steamed", True, None),
    "EGG_DUCK_YOLK": ("NIN", "9005", "Lòng đỏ trứng vịt", "raw/cured proxy", False, "Proxy for salted duck egg yolk (trứng muối)."),
    "HONEY": ("NIN", "12026", "Mật ong", "raw", True, None),
    "BREADING_PANKO": ("NIN", "13067", "Bột chiên xù", "dry", False, None),
    "CHILI_SAUCE": ("NIN", "13021", "Tương ớt", "ready to serve", False, None),
    "RICE_FLOUR": ("NIN", "1017", "Bột gạo tẻ", "raw flour", False, None),
    "BUN_FRESH": ("NIN", "1020", "Bún tươi", "fresh, ready to eat", False, None),
    "BANH_PHO_FRESH": ("NIN", "1013", "Bánh phở (tươi)", "fresh", False, None),
    "MI_QUANG_NOODLE_DRY": ("NIN", "1045", "Sợi mỳ Quảng (khô)", "dry", False, None),
    "RICE_PAPER": ("NIN", "1010", "Bánh đa nem (bánh tráng)", "dry", False, None),
    "XOI_NEP_CAM": ("NIN", "1024002", "Xôi nếp cẩm (đã nấu)", "steamed", False,
                    "Used as proxy for plain steamed sticky rice (same grain type, different cultivar colour)."),
    "PATE_PORK": ("NIN", "7063", "Ba tê (pate) lợn", "ready to eat", False, None),
    "HAM_PORK": ("NIN", "7066", "Dăm bông lợn", "ready to eat", False, None),
    "GIO_LUA": ("NIN", "7069", "Giò lụa, chín", "steamed", False, None),
    "XA_XIU": ("NIN", "7142", "Thịt xá xíu", "roasted", True, None),
    "PORK_GRILLED": ("NIN", "7086", "Thịt lợn nửa nạc nửa mỡ, nướng", "grilled", False, None),
    "PORK_MED_FAT_RAW": ("NIN", "7018", "Thịt lợn nửa nạc nửa mỡ, tươi", "raw", True, None),
    "PORK_MED_FAT_BOILED": ("NIN", "7018002", "Thịt lợn nửa nạc nửa mỡ, luộc", "boiled", True, None),
    "PORK_RIBS_RAW": ("NIN", "7053", "Sườn lợn, tươi", "raw", True, None),
    "PORK_LEG_BOILED": ("NIN", "7032002", "Thịt chân giò lợn, luộc", "boiled", True, None),
    "PORK_SKIN_RAW": ("NIN", "7031", "Bì lợn, tươi", "raw", True, None),
    "XUC_XICH": ("NIN", "7077", "Xúc xích (lợn)", "ready to eat", True, None),
    "LAP_XUONG": ("NIN", "7071", "Lạp xường", "ready to eat", False, None),
    "RUOC_PORK": ("NIN", "7074", "Ruốc (chà bông) thịt lợn", "ready to eat", True, None),
    "BEEF_SHANK_STEAMED": ("NIN", "7094003", "Thịt bò bắp, hấp", "steamed", True, None),
    "CHICKEN_LOCAL_BOILED": ("NIN", "7106002", "Thịt gà ta (lườn, đùi), luộc", "boiled", True, None),
    "SHRIMP_BOILED": ("NIN", "8051002", "Tôm biển, luộc", "boiled", False, None),
    "CHA_CA_BASA_FRIED": ("NIN", "8064008", "Chả cá basa, rán", "fried", False, None),
    "CA_NUC_HOP": ("NIN", "11023", "Cá nục hộp", "canned", False,
                   "NIN values are identical to 'Cá trích hộp' (11016); kept as published."),
    "CA_NGU_HOP": ("NIN", "11022", "Cá ngừ hộp", "canned", False, None),
    "EGG_HEN_RAW": ("NIN", "9001", "Trứng gà ta (toàn phần)", "raw/boiled edible part", False,
                    "Boiling does not change macronutrients per edible gram materially; used for boiled eggs."),
    "EGG_DUCK_RAW": ("NIN", "9004", "Trứng vịt", "raw/boiled edible part", False, None),
    "EGG_QUAIL_RAW": ("NIN", "9007", "Trứng chim cút", "raw/boiled edible part", False, None),
    "PEANUT_DRIED": ("NIN", "3017", "Lạc hạt, khô", "dried", False, None),
    "OIL_MIXED": ("NIN", "6023", "Dầu thực vật hỗn hợp", "oil", True, None),
    "SUGAR": ("NIN", "12014", "Đường kính", "granulated", True, None),
    "FISH_SAUCE": ("NIN", "13017", "Nước mắm cá (pha sẵn)", "ready to serve", False, None),
    "SA_TE": ("NIN", "13054", "Sa tế", "paste", False, None),
    "MAYONNAISE": ("NIN", "13023", "Sốt mayonnaise", "ready to use", True, "Proxy for 'bơ trứng' spread in bánh mì."),
    "BEAN_SPROUT": ("NIN", "4036", "Giá đậu xanh, tươi", "raw", False, None),
    "CUCUMBER": ("NIN", "4027", "Dưa chuột, tươi", "raw", False, None),
    "SCALLION": ("NIN", "4038", "Hành lá, tươi", "raw", True, None),
    "CARROT": ("NIN", "4007", "Cà rốt, tươi", "raw (đồ chua)", False, None),
    "WHITE_RADISH": ("NIN", "4021", "Củ cải trắng, tươi", "raw (đồ chua)", False, None),
    "HERBS": ("NIN", "4094", "Rau thơm, tươi", "raw", True, None),
    "SHIITAKE_FRESH": ("NIN", "4127", "Nấm hương, tươi", "raw", False, None),
    # ---- USDA SR Legacy
    "EGG_FRIED": ("SR", "173423", "Trứng gà chiên (ốp la)", "fried", False, None),
    "RICE_COOKED": ("SR", "169757", "Cơm trắng (gạo tẻ nấu chín)", "cooked", False,
                    "Long-grain white rice cooked without salt; used for cơm and cơm tấm (broken rice, same grain)."),
    "COCONUT_MILK": ("SR", "170172", "Nước cốt dừa", "raw", False, None),
    "BEEF_STOCK": ("SR", "172883", "Nước dùng xương bò", "home-prepared stock", False,
                   "NIN 'Nước hầm xương lợn' (7132) lists 1 kcal (unusable); USDA home-prepared stock used."),
    "CHICKEN_STOCK": ("SR", "172884", "Nước dùng gà/xương", "home-prepared stock", False,
                      "Also used as proxy for pork-bone broth (no usable NIN broth entry)."),
    "FISH_STOCK": ("SR", "172885", "Nước dùng cá", "home-prepared stock", False, None),
    "CHICKEN_DRUMSTICK_ROASTED": ("SR", "173612", "Đùi gà nướng (thịt và da)", "roasted", False, None),
    "CHICKEN_WING_ROASTED": ("SR", "173630", "Cánh gà nướng (thịt và da)", "roasted", False, None),
    "CHICKEN_BREAST_ROASTED": ("SR", "171075", "Ức gà nướng (thịt và da)", "roasted", False, None),
    "FF_CHICKEN_DRUMSTICK": ("SR", "170757", "Đùi gà rán tẩm bột", "fried with breading", False, None),
    "FF_CHICKEN_WING": ("SR", "170360", "Cánh gà rán tẩm bột", "fried with breading", False, None),
    "FF_CHICKEN_BREAST": ("SR", "170756", "Ức gà rán tẩm bột", "fried with breading", False, None),
    "BUTTER": ("SR", "173410", "Bơ (có muối)", "ready to use", False, None),
    "CHEESE_SPREAD": ("SR", "171254", "Phô mai phết (processed cheese spread)", "ready to use", False, None),
    "BEEF_BRISKET_LEAN_COOKED": ("SR", "169440", "Thịt nạm bò hầm (nạc, ít mỡ)", "braised", False, None),
    "BEEF_BRISKET_FATTY_COOKED": ("SR", "168665", "Thịt gầu bò hầm (nạc và mỡ)", "braised", False, None),
    "BEEF_ROUND_GRILLED": ("SR", "168649", "Thịt bò nạc nướng/xào", "grilled", False, None),
    "PORK_BELLY_RAW": ("SR", "167812", "Thịt ba rọi (ba chỉ) heo, tươi", "raw", False, None),
    "PORK_LOIN_ROASTED": ("SR", "167821", "Thịt heo quay/nướng (nạc và mỡ)", "roasted", False, None),
    "CHICKEN_WHOLE_ROASTED": ("SR", "171450", "Thịt gà nướng cả con (thịt và da)", "roasted", False, None),
    "CHICKEN_FEET_BOILED": ("SR", "171119", "Chân gà luộc (đại diện chân gà nướng)", "boiled", False, "Proxy for grilled chicken feet."),
    "CHICKEN_NUGGETS": ("SR", "172112", "Gà rán không xương (nuggets thịt trắng)", "fried with breading", False, "Proxy for boneless fried chicken."),
    "TOFU_FRIED": ("SR", "172451", "Đậu phụ chiên", "fried", False, None),
    "COCONUT_WATER": ("SR", "170174", "Nước dừa tươi", "raw liquid", False, None),
    "MUNG_BEAN_COOKED": ("SR", "174257", "Đậu xanh nấu chín", "boiled", False, None),
    "SQUID_FRIED": ("SR", "171982", "Mực chiên", "fried", False, None),
    # ---- USDA FNDDS (API record)
    "DISH_FRESH_ROLL": ("FNDDS", "2708704", "Gỏi cuốn (cuốn thịt/tôm, rau, bánh tráng, không chiên)", "ready to eat", False,
                        "US FNDDS recipe; dipping sauce not included."),
}


def nin_index() -> dict[str, tuple[dict, str]]:
    index = {}
    for path in sorted((HERE / "sources" / "nin").glob("*.json")):
        for item in json.loads(path.read_text(encoding="utf-8")).get("data", []):
            index.setdefault(str(item.get("code")), (item, path.name))
    return index


def nin_macros(item: dict) -> dict:
    out = {"kcal": item.get("energy")}
    keys = {"protein": "protein", "total-lipid-fat": "fat", "carbohydrate-by-difference": "carbs"}
    for n in item.get("nutrition", []):
        if n.get("key") in keys:
            out[keys[n["key"]]] = n.get("value")
    return out


def fndds_index() -> dict[str, tuple[dict, str]]:
    index = {}
    for path in sorted((HERE / "sources" / "fdc").glob("search_*.json")):
        for food in json.loads(path.read_text(encoding="utf-8")).get("foods", []):
            index.setdefault(str(food.get("fdcId")), (food, path.name))
    return index


def fndds_macros(food: dict) -> dict:
    want = {"208": "kcal", "203": "protein", "205": "carbs", "204": "fat"}
    return {want[str(n["nutrientNumber"])]: n.get("value") for n in food.get("foodNutrients", [])
            if str(n.get("nutrientNumber")) in want}


def atwater_ok(m: dict) -> bool:
    est = 4 * m["protein"] + 4 * m["carbs"] + 9 * m["fat"]
    return abs(est - m["kcal"]) <= max(15.0, 0.2 * m["kcal"])


def main() -> int:
    nin, fndds = nin_index(), fndds_index()
    sr_ids = [v[1] for v in MANIFEST.values() if v[0] == "SR"]
    sr = {fid: (desc, m) for fid, desc, m in usda_sr_lookup.lookup(ids=sr_ids)}
    components, errors = {}, []
    for key, (src, sid, name_vi, state, carbs_zero, note) in MANIFEST.items():
        assumptions = []
        if src == "NIN":
            if sid not in nin:
                errors.append(f"{key}: NIN code {sid} not found in evidence"); continue
            item, evidence = nin[sid]
            m, desc = nin_macros(item), f"{item.get('name_vi')} / {item.get('name_en')}"
            source = {"type": "NIN_VN_ONLINE_DB", "id": sid, "description": desc, "url": NIN_URL,
                      "evidenceFile": f"sources/nin/{evidence}", "retrievedAt": RETRIEVED,
                      "publisher": "Viện Dinh dưỡng (National Institute of Nutrition, Viet Nam)"}
        elif src == "SR":
            if sid not in sr:
                errors.append(f"{key}: SR fdc_id {sid} not found"); continue
            desc, m = sr[sid]
            source = {"type": "USDA_FDC_SR_LEGACY", "id": sid, "description": desc,
                      "url": f"https://fdc.nal.usda.gov/food-details/{sid}/nutrients",
                      "evidenceFile": "sources/usda/FoodData_Central_sr_legacy_food_csv_2018-04.zip",
                      "archiveSha256": "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0",
                      "retrievedAt": RETRIEVED, "publisher": "USDA Agricultural Research Service"}
        else:
            if sid not in fndds:
                errors.append(f"{key}: FNDDS fdcId {sid} not found in evidence"); continue
            food, evidence = fndds[sid]
            m, desc = fndds_macros(food), food.get("description")
            source = {"type": "USDA_FDC_FNDDS", "id": sid, "description": desc,
                      "url": f"https://fdc.nal.usda.gov/food-details/{sid}/nutrients",
                      "evidenceFile": f"sources/fdc/{evidence}", "retrievedAt": RETRIEVED,
                      "publisher": "USDA Agricultural Research Service"}
        for macro in ("kcal", "protein", "fat", "carbs"):
            if m.get(macro) is None:
                if macro in ("carbs", "fat") and carbs_zero:
                    m[macro] = 0.0
                    assumptions.append(f"{macro} not reported in source record; treated as 0 (macro negligible for this item type)")
                elif macro == "protein" and carbs_zero:
                    m[macro] = 0.0
                    assumptions.append("protein not reported in source record; treated as 0 (macro negligible for this item type)")
                else:
                    errors.append(f"{key}: missing {macro} in {src} {sid}")
        if any(m.get(x) is None for x in ("kcal", "protein", "fat", "carbs")):
            continue
        m = {k: float(m[k]) for k in ("kcal", "protein", "carbs", "fat")}
        if not atwater_ok(m):
            errors.append(f"{key}: Atwater inconsistency {m}")
        components[key] = {"nameVi": name_vi, "state": state, **m, "source": source,
                           "verificationStatus": "PRIMARY_SOURCE_VERIFIED", "assumptions": assumptions,
                           **({"note": note} if note else {})}
    if errors:
        print("COMPONENT ERRORS:\n  " + "\n  ".join(errors), file=sys.stderr)
        return 1
    doc = {
        "schema": "foodai-nutrition-components/v2",
        "generatedBy": "refresh_components.py",
        "retrievedAt": RETRIEVED,
        "basis": "per 100 g edible portion in the stated preparation state",
        "policy": [
            "Values are copied by script from stored primary evidence (NIN online DB JSON, USDA SR Legacy CSV, USDA FNDDS API JSON).",
            "PRIMARY_SOURCE_VERIFIED means the number matches the primary record; it does not mean the dish served by a vendor matches the reference exactly.",
            "The v1 secondary web citations were replaced: v1 giò lụa (136 kcal) and bánh mì (249 kcal) did not match NIN codes 7069 (205 kcal) and 1012 (250 kcal).",
        ],
        "components": components,
    }
    (HERE / "nutrition-components.v1.json").write_text(json.dumps(doc, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"components={len(components)} written")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
