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
  }
]);

if (typeof window !== "undefined") {
	window.AUTH_MEDIA_CONFIG = AUTH_MEDIA_CONFIG;
	window.FOOD_IMAGE_BY_KEY = FOOD_IMAGE_BY_KEY;
	window.FOOD_IMAGE_BY_NAME_INDEX = FOOD_IMAGE_BY_NAME_INDEX;
}
