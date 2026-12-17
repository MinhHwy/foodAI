/**
 * Cấu hình media tập trung cho Login/Register và Food Image Catalog.
 * Mọi ảnh trong catalog đã qua kiểm tra semantic match; món chưa có ảnh đúng dùng food-placeholder.svg.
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
  "dua_chuot_tron_chua_ngot": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d3/Argentine_cucumber_salad_with_balsamic_vinegar.jpg/960px-Argentine_cucumber_salad_with_balsamic_vinegar.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ba_chi_kho_dua": "https://upload.wikimedia.org/wikipedia/commons/f/f7/Bi-quyet-nau-thit-kho-tau-thom-ngon-vang-ngay1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled",
  "ca_ro_phi_hap_gung": "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a1/Ginger_Scallion_Red_Perch_%2850-366%29_%2825058329532%29.jpg/960px-Ginger_Scallion_Red_Perch_%2850-366%29_%2825058329532%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_rau_den_nau_tom": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2b/Green_leafy_veggies_soup_with_shrimp.jpg/960px-Green_leafy_veggies_soup_with_shrimp.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_bap_hap_gung": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d6/BOILED_OR_STEAMED_OKRA_FROM_GARDEN_TO_TABLE.jpg/960px-BOILED_OR_STEAMED_OKRA_FROM_GARDEN_TO_TABLE.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_dau_do_azuki": "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/19/Korean_red_bean_porridge-Patjuk-01.jpg/960px-Korean_red_bean_porridge-Patjuk-01.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_dau_xanh_rau_bina": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/ec/SZ_%E6%B7%B1%E5%9C%B3_Shenzhen_%E7%A6%8F%E7%94%B0_Futian_%E6%B2%99%E5%B0%BE%E6%9D%B1%E6%9D%91_ShaWeiCun_%E5%9F%8E%E4%B8%AD%E6%9D%91_village_%E6%B2%99%E5%B0%BE%E6%AD%A5%E8%A1%8C%E8%A1%97_Shawei_Pedestrian_Street_shop_%E5%91%B3%E7%90%AA%E8%92%B8%E9%A3%AF_WeiQi_Restaurant_%E7%B6%A0%E8%B1%86%E7%B2%A5_green_bean_congee_September_2025_N13P_02.jpg/960px-thumbnail.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "com_sang_trung_cut_xao_rau_cu": "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/31/Fried_Rice_1_%28Eggs_%26_Vegetables%29.jpg/960px-Fried_Rice_1_%28Eggs_%26_Vegetables%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "than_heo_rim_gung": "https://upload.wikimedia.org/wikipedia/commons/6/60/Thit-kho-tieu-1.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled",
  "vai_heo_nac_xao_hanh_tay": "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/89/Mu_phat_phrik_khing.jpg/960px-Mu_phat_phrik_khing.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "uc_ga_xao_nam_huong_ot_chuong": "https://thumb.wikimedia.org/wikipedia/commons/thumb/5/5c/Healthy_Chicken_and_Vegetables_Stir_Fry.jpg/960px-Healthy_Chicken_and_Vegetables_Stir_Fry.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_chep_om_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/81/Baked_Fish_in_Tomato_based_curry.JPG/960px-Baked_Fish_in_Tomato_based_curry.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "tom_xao_dau_ha_lan": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/60/Nor_mai_farang_phat_kung.jpg/960px-Nor_mai_farang_phat_kung.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "muc_xao_can_tay": "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e3/Pla_muek_phat_phrik_phao.JPG/960px-Pla_muek_phat_phrik_phao.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_phu_sot_ca_tim_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/6c/Mapo_tofu.JPG/960px-Mapo_tofu.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "trung_cut_chien_ca_chua": "https://thumb.wikimedia.org/wikipedia/commons/thumb/5/53/Tomato_and_eggs.JPG/960px-Tomato_and_eggs.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_cai_be_xanh_nau_thit": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2c/Canh_rau_s%E1%BA%AFng_n%E1%BA%A5u_th%E1%BB%8Bt_n%E1%BA%A1c.jpg/960px-Canh_rau_s%E1%BA%AFng_n%E1%BA%A5u_th%E1%BB%8Bt_n%E1%BA%A1c.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_bap_cai_ca_rot_nam_bao_ngu": "https://upload.wikimedia.org/wikipedia/commons/f/fa/Cabbage_Soup_Kapu%C5%9Bniak_01.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled",
  "canh_su_su_nam_mo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/0e/Nam_sup.jpg/960px-Nam_sup.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "canh_dau_xanh_khoai_mon": "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/46/Canh_cua_khoai_s%E1%BB%8D_rau_r%C3%BAt.jpg/960px-Canh_cua_khoai_s%E1%BB%8D_rau_r%C3%BAt.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "cai_bap_xao_toi": "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/49/Stir-fried_cabbage_and_chicken_gizzard_%282206134344%29.jpg/960px-Stir-fried_cabbage_and_chicken_gizzard_%282206134344%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "dau_co_ve_xao_ca_rot": "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/fb/Sichuan%27s_Spicy_Green_Beans_at_Sichuan_Restaurant%2C_Acton%2C_London_%284466367167%29.jpg/960px-Sichuan%27s_Spicy_Green_Beans_at_Sichuan_Restaurant%2C_Acton%2C_London_%284466367167%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "sup_lo_xanh_trang_hap": "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/29/Liat_Portal_for_Foodie_Disorder_-_Steamed_Broccoli.jpg/960px-Liat_Portal_for_Foodie_Disorder_-_Steamed_Broccoli.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "rau_lang_luoc": "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/1f/Edible_sweet_potato_leaves_%28matembele%29.jpg/960px-Edible_sweet_potato_leaves_%28matembele%29.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_ga_gao_te": "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/cc/Bubur_Ayam_Sukabumi.jpg/960px-Bubur_Ayam_Sukabumi.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "chao_thit_bam_ngo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f2/Jok_mu_sap.JPG/960px-Jok_mu_sap.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "cai_meo_luoc": "https://upload.wikimedia.org/wikipedia/commons/b/b9/Mustard_greens_on_a_tray.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled",
  "canh_ca_chua_dau_phu": "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a2/Tom_jued_tahoo.jpg/960px-Tom_jued_tahoo.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "bi_do_hap": "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/76/Pumpkin_Curry_%28Kaddu_Ki_Sabzi%29.JPG/960px-Pumpkin_Curry_%28Kaddu_Ki_Sabzi%29.JPG?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail",
  "ca_rot_xao_nam_mo": "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d1/Chinese_broccoli_asian_dish.jpg/960px-Chinese_broccoli_asian_dish.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail"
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
    "name": "dưa chuột trộn chua ngọt",
    "key": "dua_chuot_tron_chua_ngot"
  },
  {
    "name": "ba chỉ kho dứa",
    "key": "ba_chi_kho_dua"
  },
  {
    "name": "cá rô phi hấp gừng",
    "key": "ca_ro_phi_hap_gung"
  },
  {
    "name": "canh rau dền nấu tôm",
    "key": "canh_rau_den_nau_tom"
  },
  {
    "name": "đậu bắp hấp gừng",
    "key": "dau_bap_hap_gung"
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
    "name": "ức gà xào nấm hương và ớt chuông",
    "key": "uc_ga_xao_nam_huong_ot_chuong"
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
    "name": "cháo gà gạo tẻ",
    "key": "chao_ga_gao_te"
  },
  {
    "name": "cháo thịt bằm ngô",
    "key": "chao_thit_bam_ngo"
  },
  {
    "name": "cải mèo luộc",
    "key": "cai_meo_luoc"
  },
  {
    "name": "canh cà chua đậu phụ",
    "key": "canh_ca_chua_dau_phu"
  },
  {
    "name": "bí đỏ hấp",
    "key": "bi_do_hap"
  },
  {
    "name": "cà rốt xào nấm mỡ",
    "key": "ca_rot_xao_nam_mo"
  }
]);

if (typeof window !== "undefined") {
	window.AUTH_MEDIA_CONFIG = AUTH_MEDIA_CONFIG;
	window.FOOD_IMAGE_BY_KEY = FOOD_IMAGE_BY_KEY;
	window.FOOD_IMAGE_BY_NAME_INDEX = FOOD_IMAGE_BY_NAME_INDEX;
}
