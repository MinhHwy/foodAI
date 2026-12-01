/**
 * Cấu hình media tập trung cho Login/Register và Food Image Catalog (20 món YOLO + 30 công thức).
 * Nguồn ảnh: local assets + Wikimedia Commons (đã kiểm tra HTTP 200 & image/* MIME type).
 */
const AUTH_MEDIA_CONFIG = Object.freeze({
	videoUrl: "https://assets.mixkit.co/videos/44001/44001-720.mp4",
	posterUrl: "images/4360301e-fdba-4722-84fa-df1e0c6747de.png",
	autoplay: true,
	muted: true,
	loop: true,
	playsinline: true
});

const FOOD_IMAGE_BY_KEY = Object.freeze({
  "pho_bo": "images/4360301e-fdba-4722-84fa-df1e0c6747de.png",
  "pho_ga": "images/014fe67b-34dd-403d-99aa-fe77a91c404f.png",
  "com_ca_hoi": "images/0fa47306-aff1-4c57-b429-216b9e8407b4.png",
  "banh_bao": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d8/Banh_Bao_at_Tay_Son_Binh_Dinh_Vietnam.JPG/960px-Banh_Bao_at_Tay_Son_Binh_Dinh_Vietnam.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "banh_can": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d0/Banh_can_tui_ve.jpg/960px-Banh_can_tui_ve.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "banh_cuon": "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/1b/Banh-cuon-hanoi.jpg/960px-Banh-cuon-hanoi.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "banh_khot": "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/3a/Brodard_-_Banh_khot.jpg/960px-Brodard_-_Banh_khot.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "banh_mi": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/66/Banh_mi_PaMi_1.jpg/960px-Banh_mi_PaMi_1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "banh_xeo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e5/B%C3%A1nh_x%C3%A8o_1.jpg/960px-B%C3%A1nh_x%C3%A8o_1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "bun_bo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/00/Bun-Bo-Hue-from-Huong-Giang-2011.jpg/960px-Bun-Bo-Hue-from-Huong-Giang-2011.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "bun_cha": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7f/Bun-cha-hanoi.jpg/960px-Bun-cha-hanoi.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_chien": "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/30/Chunks_of_Fried_Fish_%2812000962165%29.jpg/960px-Chunks_of_Fried_Fish_%2812000962165%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_long": "https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b7/A_Bowl_of_Pork_and_Pork_Liver_Congee_from_Fat_Kee_Congee_and_Rice_Noodle_Roll.jpg/960px-A_Bowl_of_Pork_and_Pork_Liver_Congee_from_Fat_Kee_Congee_and_Rice_Noodle_Roll.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "com_ga": "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c5/Com_ga_Viet_Nam_voi_ga_luoc_com_vang_va_nuoc_cham.jpg/960px-Com_ga_Viet_Nam_voi_ga_luoc_com_vang_va_nuoc_cham.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "com_tam": "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8e/Com-Tam-2008.jpg/960px-Com-Tam-2008.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ga_nuong": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/78/Dui_ga_nuong_hosin_sauce_1.jpg/960px-Dui_ga_nuong_hosin_sauce_1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ga_ran": "https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b2/Crispy_Fried_Chicken_Drumsticks_Leg_Piece.jpg/960px-Crispy_Fried_Chicken_Drumsticks_Leg_Piece.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "goi_cuon": "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f2/Goi_cuon_Phuongnhu.JPG/960px-Goi_cuon_Phuongnhu.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "mi_quang": "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/44/Mi_Quang_-_Quan_Hat_Mi_Quang%2C_Cao_Lau_VND2000.jpg/960px-Mi_Quang_-_Quan_Hat_Mi_Quang%2C_Cao_Lau_VND2000.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "nem_nuong": "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/9b/Brodard_-_Nem_nuong_cuon_and_chao_tom_cuon.jpg/960px-Brodard_-_Nem_nuong_cuon_and_chao_tom_cuon.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "thit_kho_trung": "https://upload.wikimedia.org/wikipedia/commons/f/f7/Bi-quyet-nau-thit-kho-tau-thom-ngon-vang-ngay1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled",
  "xoi_man": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/75/Xoi_ABC.png/960px-Xoi_ABC.png?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_ca_chua_dau_phu": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e8/2019_01_Yen_tafo.jpg/960px-2019_01_Yen_tafo.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dua_chuot_tron_chua_ngot": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d3/Argentine_cucumber_salad_with_balsamic_vinegar.jpg/960px-Argentine_cucumber_salad_with_balsamic_vinegar.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "bi_do_hap": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/24/Khao_niao_sangkhaya.JPG/960px-Khao_niao_sangkhaya.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_rot_xao_nam_mo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/83/DFC_0765_Colorful_stir-fry_with_baby_corn_cashews_and_fresh_greens_garnished_with_an_edible_purple_orchid.jpg/960px-DFC_0765_Colorful_stir-fry_with_baby_corn_cashews_and_fresh_greens_garnished_with_an_edible_purple_orchid.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "cai_meo_luoc": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/de/Mixed_greens%2C_sweet_peppers%2C_anchovies%2C_hard-boiled_egg%2C_and_cheddar_cheese%2C_with_mustard_and_black_pepper_on_toasted_homemade_bread_-_Massachusetts.jpg/960px-Mixed_greens%2C_sweet_peppers%2C_anchovies%2C_hard-boiled_egg%2C_and_cheddar_cheese%2C_with_mustard_and_black_pepper_on_toasted_homemade_bread_-_Massachusetts.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "than_heo_rim_gung": "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c1/Carrying_four_plates_%284456993086%29.jpg/960px-Carrying_four_plates_%284456993086%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "vai_heo_nac_xao_hanh_tay": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e6/Birthday_party_thali_-_Pulao%2C_chana_dal%2C_pork_with_potato_curry%2C_pork_stir-fried_with_lai_sak_%28mustard_greens%29_and_onion%2C_crispy_potato_fries%2C_brinjal_dipped_in_besan_batter_fry%2C_green_chutney%2C_and_mango_achaar.jpg/960px-thumbnail.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ba_chi_kho_dua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/64/Red_Braised_Pork_Belly_Bao_-_Tiger_Bites_Pig_2025-11-20.jpg/960px-Red_Braised_Pork_Belly_Bao_-_Tiger_Bites_Pig_2025-11-20.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "uc_ga_xao_nam_huong_va_ot_chuong": "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/36/Beef_and_Pea_Pod_Stir_Fry_%284423896316%29.jpg/960px-Beef_and_Pea_Pod_Stir_Fry_%284423896316%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_ro_phi_hap_gung": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/6c/HK_KTD_%E8%A7%80%E5%A1%98_Kwun_Tong_%E7%89%9B%E9%A0%AD%E8%A7%92%E9%81%93_Ngau_Tau_Kok_Road_%E8%A3%95%E6%B0%91%E4%B8%AD%E5%BF%83_U-Mall_shop_%E7%BF%A0%E6%B9%96%E6%B5%B7%E9%AE%AE%E9%85%92%E5%AE%B6_Green_Wood_Seafood_Restaurant_%E9%A3%B2%E6%97%A9%E8%8C%B6_team_steamed_dim_sum_%E8%96%91%E7%B5%B2%E5%92%B8%E9%AD%9A%E8%82%89%E9%A4%85%E9%A3%AF_salt_fish_minced_pork_rice_May_2025_R12S_01.jpg/960px-thumbnail.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_chep_om_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/5/59/King_of_Tomato_Broth_-_Yun_Gui_Chuan%2C_Brick_Lane_2026-09-22.jpg/960px-King_of_Tomato_Broth_-_Yun_Gui_Chuan%2C_Brick_Lane_2026-09-22.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "tom_xao_dau_ha_lan": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/6d/Filipino_Chop_Suey.jpg/960px-Filipino_Chop_Suey.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "muc_xao_can_tay": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/28/HK_TKL_%E8%AA%BF%E6%99%AF%E5%B6%BA_Tiu_Keng_Leng_%E5%BD%A9%E6%98%8E%E8%A1%97_Choi_Ming_Street_%E6%99%AF%E5%B6%BA%E9%81%93_King_Ling_Road_%E5%BD%A9%E6%98%8E%E5%95%86%E5%A0%B4_Choi_Ming_Shopping_Centre_%E8%8C%B6%E9%AD%9A%E9%A3%AF%E5%90%8E_restaurant_menu_January_2023_Px3.jpg/960px-thumbnail.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_phu_sot_ca_tim_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/69/Jisaku_Kaiseki_Ryori_01.jpg/960px-Jisaku_Kaiseki_Ryori_01.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "trung_cut_chien_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e7/6-_Haricots_Vert_-_Quail_Egg%2C_Taggiasche_Olive%2C_Dry_Farmed_Tomato.jpg/960px-6-_Haricots_Vert_-_Quail_Egg%2C_Taggiasche_Olive%2C_Dry_Farmed_Tomato.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_rau_den_nau_tom": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2b/Green_leafy_veggies_soup_with_shrimp.jpg/960px-Green_leafy_veggies_soup_with_shrimp.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_cai_be_xanh_nau_thit": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7d/Beef_Noodle_Soup_%28braised_beef_shank%2C_mustard_greens%2C_baby_bok_choy%29_July_2023.JPG/960px-Beef_Noodle_Soup_%28braised_beef_shank%2C_mustard_greens%2C_baby_bok_choy%29_July_2023.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_bap_cai_ca_rot_nam_bao_ngu": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7c/-2022-02-01_Bowl_of_spring_vegetable_soup%2C_Trimingham%2C_Norfolk.JPG/960px--2022-02-01_Bowl_of_spring_vegetable_soup%2C_Trimingham%2C_Norfolk.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_su_su_nam_mo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/ec/Chestnut_and_Mushroom_soup_Central_Bar_%26_Kitchen_Subscription_Rooms_Stroud_Gloucestershire_England.jpg/960px-Chestnut_and_Mushroom_soup_Central_Bar_%26_Kitchen_Subscription_Rooms_Stroud_Gloucestershire_England.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_dau_xanh_khoai_mon": "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c4/Ginisang_munggo_with_fried_bangus.jpg/960px-Ginisang_munggo_with_fried_bangus.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "cai_bap_xao_toi": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d3/0247Saut%C3%A9ed_fried_tofu%2C_cabbage_and_fried_shumai_13.jpg/960px-0247Saut%C3%A9ed_fried_tofu%2C_cabbage_and_fried_shumai_13.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_co_ve_xao_ca_rot": "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/1d/9689Saut%C3%A9ed_winged_bean_green_beans_tofu%2C_egg_noodles_thick_string%2C_vienna_sausage_annatto_06.jpg/960px-9689Saut%C3%A9ed_winged_bean_green_beans_tofu%2C_egg_noodles_thick_string%2C_vienna_sausage_annatto_06.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "sup_lo_xanh_trang_hap": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2e/Dish_of_stewed_pork%2C_Romanesco_and_broccoli%2C_and_steamed_egg%2C_Singapore_-_20150129.jpg/960px-Dish_of_stewed_pork%2C_Romanesco_and_broccoli%2C_and_steamed_egg%2C_Singapore_-_20150129.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "rau_lang_luoc": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/65/%27Chutiya_lopha%27_or_Perennial_Buckwheat_leaves%2C_Polygonaceae%28Buckwheat_family%29.jpg/960px-%27Chutiya_lopha%27_or_Perennial_Buckwheat_leaves%2C_Polygonaceae%28Buckwheat_family%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_bap_hap_gung": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d6/BOILED_OR_STEAMED_OKRA_FROM_GARDEN_TO_TABLE.jpg/960px-BOILED_OR_STEAMED_OKRA_FROM_GARDEN_TO_TABLE.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_ga_gao_te": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/20/A_BOWL_OF_FOXTAIL_MILLET_CONGEE.jpg/960px-A_BOWL_OF_FOXTAIL_MILLET_CONGEE.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_thit_bam_ngo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f8/A_century_eggs_and_Pork_Congee_from_Chi_Kee_Congee_Shop.jpg/960px-A_century_eggs_and_Pork_Congee_from_Chi_Kee_Congee_Shop.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_dau_do_azuki": "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/19/Korean_red_bean_porridge-Patjuk-01.jpg/960px-Korean_red_bean_porridge-Patjuk-01.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_dau_xanh_rau_bina": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/ec/SZ_%E6%B7%B1%E5%9C%B3_Shenzhen_%E7%A6%8F%E7%94%B0_Futian_%E6%B2%99%E5%B0%BE%E6%9D%B1%E6%9D%91_ShaWeiCun_%E5%9F%8E%E4%B8%AD%E6%9D%91_village_%E6%B2%99%E5%B0%BE%E6%AD%A5%E8%A1%8C%E8%A1%97_Shawei_Pedestrian_Street_shop_%E5%91%B3%E7%90%AA%E8%92%B8%E9%A3%AF_WeiQi_Restaurant_%E7%B6%A0%E8%B1%86%E7%B2%A5_green_bean_congee_September_2025_N13P_02.jpg/960px-thumbnail.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "com_sang_trung_cut_xao_rau_cu": "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/31/Fried_Rice_1_%28Eggs_%26_Vegetables%29.jpg/960px-Fried_Rice_1_%28Eggs_%26_Vegetables%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail"
});

const FOOD_IMAGE_BY_NAME_INDEX = Object.freeze([
  {
    "name": "bánh bao",
    "key": "banh_bao"
  },
  {
    "name": "bánh căn",
    "key": "banh_can"
  },
  {
    "name": "bánh cuốn",
    "key": "banh_cuon"
  },
  {
    "name": "bánh khọt",
    "key": "banh_khot"
  },
  {
    "name": "bánh mì",
    "key": "banh_mi"
  },
  {
    "name": "bánh xèo",
    "key": "banh_xeo"
  },
  {
    "name": "bún bò",
    "key": "bun_bo"
  },
  {
    "name": "bún chả",
    "key": "bun_cha"
  },
  {
    "name": "cá chiên",
    "key": "ca_chien"
  },
  {
    "name": "cháo lòng",
    "key": "chao_long"
  },
  {
    "name": "cơm gà",
    "key": "com_ga"
  },
  {
    "name": "cơm tấm",
    "key": "com_tam"
  },
  {
    "name": "gà nướng",
    "key": "ga_nuong"
  },
  {
    "name": "gà rán",
    "key": "ga_ran"
  },
  {
    "name": "gỏi cuốn",
    "key": "goi_cuon"
  },
  {
    "name": "mì quảng",
    "key": "mi_quang"
  },
  {
    "name": "nem nướng",
    "key": "nem_nuong"
  },
  {
    "name": "phở bò",
    "key": "pho_bo"
  },
  {
    "name": "thịt kho trứng",
    "key": "thit_kho_trung"
  },
  {
    "name": "xôi mặn",
    "key": "xoi_man"
  },
  {
    "name": "canh cà chua đậu phụ",
    "key": "canh_ca_chua_dau_phu"
  },
  {
    "name": "dưa chuột trộn chua ngọt",
    "key": "dua_chuot_tron_chua_ngot"
  },
  {
    "name": "bí đỏ hấp",
    "key": "bi_do_hap"
  },
  {
    "name": "cà rốt xào nấm mỡ",
    "key": "ca_rot_xao_nam_mo"
  },
  {
    "name": "cải mèo luộc",
    "key": "cai_meo_luoc"
  },
  {
    "name": "thăn heo rim gừng",
    "key": "than_heo_rim_gung"
  },
  {
    "name": "vai heo nạc xào hành tây",
    "key": "vai_heo_nac_xao_hanh_tay"
  },
  {
    "name": "ba chỉ kho dứa",
    "key": "ba_chi_kho_dua"
  },
  {
    "name": "ức gà xào nấm hương và ớt chuông",
    "key": "uc_ga_xao_nam_huong_va_ot_chuong"
  },
  {
    "name": "cá rô phi hấp gừng",
    "key": "ca_ro_phi_hap_gung"
  },
  {
    "name": "cá chép om cà chua",
    "key": "ca_chep_om_ca_chua"
  },
  {
    "name": "tôm xào đậu hà lan",
    "key": "tom_xao_dau_ha_lan"
  },
  {
    "name": "mực xào cần tây",
    "key": "muc_xao_can_tay"
  },
  {
    "name": "đậu phụ sốt cà tím cà chua",
    "key": "dau_phu_sot_ca_tim_ca_chua"
  },
  {
    "name": "trứng cút chiên cà chua",
    "key": "trung_cut_chien_ca_chua"
  },
  {
    "name": "canh rau dền nấu tôm",
    "key": "canh_rau_den_nau_tom"
  },
  {
    "name": "canh cải bẹ xanh nấu thịt",
    "key": "canh_cai_be_xanh_nau_thit"
  },
  {
    "name": "canh bắp cải cà rốt nấm bào ngư",
    "key": "canh_bap_cai_ca_rot_nam_bao_ngu"
  },
  {
    "name": "canh su su nấm mỡ",
    "key": "canh_su_su_nam_mo"
  },
  {
    "name": "canh đậu xanh khoai môn",
    "key": "canh_dau_xanh_khoai_mon"
  },
  {
    "name": "cải bắp xào tỏi",
    "key": "cai_bap_xao_toi"
  },
  {
    "name": "đậu cô ve xào cà rốt",
    "key": "dau_co_ve_xao_ca_rot"
  },
  {
    "name": "súp lơ xanh trắng hấp",
    "key": "sup_lo_xanh_trang_hap"
  },
  {
    "name": "rau lang luộc",
    "key": "rau_lang_luoc"
  },
  {
    "name": "đậu bắp hấp gừng",
    "key": "dau_bap_hap_gung"
  },
  {
    "name": "cháo gà gạo tẻ",
    "key": "chao_ga_gao_te"
  },
  {
    "name": "cháo thịt bằm ngô",
    "key": "chao_thit_bam_ngo"
  },
  {
    "name": "cháo đậu đỏ azuki",
    "key": "chao_dau_do_azuki"
  },
  {
    "name": "cháo đậu xanh rau bina",
    "key": "chao_dau_xanh_rau_bina"
  },
  {
    "name": "cơm sáng trứng cút xào rau củ",
    "key": "com_sang_trung_cut_xao_rau_cu"
  }
]);

if (typeof window !== "undefined") {
	window.AUTH_MEDIA_CONFIG = AUTH_MEDIA_CONFIG;
	window.FOOD_IMAGE_BY_KEY = FOOD_IMAGE_BY_KEY;
	window.FOOD_IMAGE_BY_NAME_INDEX = FOOD_IMAGE_BY_NAME_INDEX;
}
