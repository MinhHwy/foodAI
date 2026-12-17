-- FINAL-POLISH-01 (Recipe Content Editorial): Natural, concise Vietnamese titles & cooking steps for all 30 published recipes.
-- Preserves source_name, source_record_id, permission_verified, and recipe_ingredients.
-- Target: foodai_staging (run only after verified backup and Owner permission; never reset DB).

START TRANSACTION;

-- 1. Cải mèo luộc (Sa Pa Cookbook 2024)
UPDATE recipes SET title = 'Cải mèo luộc' WHERE recipe_key = 'data03-sapa-boiled-mustard-yield2-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Nhặt bỏ gốc già, rửa sạch cải mèo dưới vòi nước rồi để ráo.'
  WHEN 2 THEN 'Đun sôi nồi nước, cho cải vào luộc trên lửa vừa khoảng 3–4 phút đến khi chín tới.'
  WHEN 3 THEN 'Vớt cải ra đĩa, dùng nóng kèm nước chấm tùy thích.'
  ELSE s.instruction END WHERE r.recipe_key = 'data03-sapa-boiled-mustard-yield2-v1';

-- 2-5. Data03b 4 recipes
UPDATE recipes SET title = 'Canh cà chua đậu phụ' WHERE recipe_key = 'data03b-tomato-tofu-soup-v1';
UPDATE recipes SET title = 'Dưa chuột trộn chua ngọt' WHERE recipe_key = 'data03b-cucumber-sweet-sour-v1';
UPDATE recipes SET title = 'Bí đỏ hấp' WHERE recipe_key = 'data03b-steamed-pumpkin-v1';
UPDATE recipes SET title = 'Cà rốt xào nấm mỡ' WHERE recipe_key = 'data03b-carrot-mushroom-stirfry-v1';

-- 6-30. Data07 25 recipes (clean titles & natural steps)
UPDATE recipes SET title = 'Thăn heo rim gừng' WHERE recipe_key = 'data07-m01-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Thái mỏng thịt thăn heo; gừng thái sợi, hành tím và tỏi băm nhỏ.'
  WHEN 2 THEN 'Phi thơm hành tỏi với chút dầu, cho thịt thăn vào đảo săn trên lửa vừa.'
  WHEN 3 THEN 'Thêm gừng và gia vị vừa ăn, rim nhỏ lửa đến khi thịt thấm đều và nước sánh nhẹ.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m01-v1';

UPDATE recipes SET title = 'Vai heo nạc xào hành tây' WHERE recipe_key = 'data07-m02-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Thái thịt nạc vai miếng vừa ăn; hành tây và ớt chuông xanh thái múi cau.'
  WHEN 2 THEN 'Xào nhanh thịt heo trên lửa lớn đến khi săn lại rồi trút ra đĩa.'
  WHEN 3 THEN 'Xào hành tây và ớt chuông vừa chín tới, cho thịt vào đảo đều, nêm vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m02-v1';

UPDATE recipes SET title = 'Ba chỉ kho dứa' WHERE recipe_key = 'data07-m03-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Thái thịt ba chỉ miếng vừa ăn, dứa cắt lát vừa, hành tím băm nhỏ.'
  WHEN 2 THEN 'Phi thơm hành tím, cho thịt ba chỉ vào đảo săn cho ra bớt mỡ.'
  WHEN 3 THEN 'Thêm dứa, nước lọc và gia vị, kho lửa nhỏ 15–20 phút đến khi thịt mềm thấm vị.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m03-v1';

UPDATE recipes SET title = 'Ức gà xào nấm hương và ớt chuông' WHERE recipe_key = 'data07-m04-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Thái lát ức gà, nấm hương tươi cắt đôi, hành tây và ớt chuông đỏ thái miếng vừa.'
  WHEN 2 THEN 'Xào nhanh ức gà trên lửa lớn cho chín săn rồi để riêng.'
  WHEN 3 THEN 'Xào nấm hương, hành tây và ớt chuông, cho gà vào đảo đều và nêm vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m04-v1';

UPDATE recipes SET title = 'Cá rô phi hấp gừng' WHERE recipe_key = 'data07-m05-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Làm sạch phi lê cá rô phi, khứa nhẹ; gừng thái sợi, hành tây và hành lá cắt khúc.'
  WHEN 2 THEN 'Xếp cá vào đĩa sâu lòng, rải gừng và hành tây lên trên, ướp nhẹ gia vị.'
  WHEN 3 THEN 'Hấp cách thủy khoảng 10–12 phút cho cá chín mềm, rắc hành lá trước khi dùng nóng.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m05-v1';

UPDATE recipes SET title = 'Cá chép om cà chua' WHERE recipe_key = 'data07-m06-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Sơ chế cá chép sạch, cắt khúc vừa; cà chua bổ múi cau, hành lá và thì là rửa sạch.'
  WHEN 2 THEN 'Xào cà chua với chút dầu đến khi mềm tạo màu, thêm nước vừa ngập cá và đun sôi.'
  WHEN 3 THEN 'Cho cá vào om lửa nhỏ 15 phút cho thấm vị, nêm lại rồi thêm hành lá trước khi tắt bếp.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m06-v1';

UPDATE recipes SET title = 'Tôm xào đậu Hà Lan' WHERE recipe_key = 'data07-m07-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Tôm bóc vỏ, bỏ chỉ lưng; cà rốt thái lát mỏng, đậu Hà Lan rửa sạch, tỏi băm.'
  WHEN 2 THEN 'Phi thơm tỏi, cho tôm vào xào nhanh đến khi chuyển màu hồng cam.'
  WHEN 3 THEN 'Thêm cà rốt và đậu Hà Lan vào đảo đều 2–3 phút trên lửa lớn, nêm vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m07-v1';

UPDATE recipes SET title = 'Mực xào cần tây' WHERE recipe_key = 'data07-m08-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Làm sạch mực, thái miếng vừa ăn; gừng thái sợi, hành tây bổ múi, cần tây cắt khúc.'
  WHEN 2 THEN 'Xào nhanh mực với gừng trên lửa lớn khoảng 2 phút cho săn rồi trút ra.'
  WHEN 3 THEN 'Xào hành tây và cần tây vừa chín tới, cho mực vào đảo đều rồi tắt bếp ngay.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m08-v1';

UPDATE recipes SET title = 'Đậu phụ sốt cà tím cà chua' WHERE recipe_key = 'data07-m09-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Cắt đậu phụ miếng vuông, cà tím thái khúc vừa, cà chua băm nhỏ.'
  WHEN 2 THEN 'Áp chảo vàng nhẹ đậu phụ và cà tím cho săn mặt.'
  WHEN 3 THEN 'Xào chín mềm cà chua thành sốt, cho đậu phụ và cà tím vào rim nhỏ lửa 5 phút.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m09-v1';

UPDATE recipes SET title = 'Trứng cút chiên cà chua' WHERE recipe_key = 'data07-m10-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Đập trứng cút ra bát, đánh tan nhẹ; cà chua thái hạt lựu, hành lá thái nhỏ.'
  WHEN 2 THEN 'Xào mềm cà chua với chút dầu ăn và gia vị.'
  WHEN 3 THEN 'Đổ trứng cút vào đảo hoặc chiên chín tới, rắc hành lá rồi dùng nóng.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-m10-v1';

UPDATE recipes SET title = 'Canh rau dền nấu tôm' WHERE recipe_key = 'data07-c11-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Nhặt rửa sạch rau dền; tôm bóc vỏ, băm nhỏ, hành tím băm nhuyễn.'
  WHEN 2 THEN 'Phi thơm hành tím, xào săn tôm rồi đổ nước vào đun sôi.'
  WHEN 3 THEN 'Cho rau dền vào nấu sôi lại 2–3 phút, nêm vừa ăn rồi tắt bếp.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-c11-v1';

UPDATE recipes SET title = 'Canh cải bẹ xanh nấu thịt' WHERE recipe_key = 'data07-c12-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Rửa sạch cải bẹ xanh, cắt khúc; thịt thăn heo băm nhỏ, gừng thái sợi.'
  WHEN 2 THEN 'Đun sôi nước với vài sợi gừng, thả thịt băm vào nấu chín và hớt bọt.'
  WHEN 3 THEN 'Cho cải bẹ xanh vào nấu chín tới, nêm gia vị vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-c12-v1';

UPDATE recipes SET title = 'Canh bắp cải cà rốt nấm bào ngư' WHERE recipe_key = 'data07-c13-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Thái bắp cải, cà rốt thái lát mỏng, nấm bào ngư xé sợi vừa ăn, hành lá cắt nhỏ.'
  WHEN 2 THEN 'Đun sôi nước, cho cà rốt vào nấu trước 3 phút cho mềm nhẹ.'
  WHEN 3 THEN 'Thêm bắp cải và nấm bào ngư nấu sôi lại 2–3 phút, nêm vừa ăn và rắc hành lá.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-c13-v1';

UPDATE recipes SET title = 'Canh su su nấm mỡ' WHERE recipe_key = 'data07-c14-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Gọt vỏ su su, bỏ lõi, thái miếng vừa ăn; nấm mỡ rửa sạch cắt lát, hành lá thái nhỏ.'
  WHEN 2 THEN 'Đun sôi nước, cho su su vào nấu khoảng 4–5 phút đến khi gần mềm.'
  WHEN 3 THEN 'Cho nấm mỡ vào nấu thêm 2 phút, nêm gia vị vừa ăn và rắc hành lá.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-c14-v1';

UPDATE recipes SET title = 'Canh đậu xanh khoai môn' WHERE recipe_key = 'data07-c15-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Vo sạch đậu xanh nguyên hạt, ngâm 30 phút; gọt vỏ khoai môn và cắt miếng vuông.'
  WHEN 2 THEN 'Nấu đậu xanh với nước đến khi hạt nở mềm.'
  WHEN 3 THEN 'Cho khoai môn vào nấu thêm 10 phút cho bở mềm, nêm nhẹ gia vị và thêm hành lá.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-c15-v1';

UPDATE recipes SET title = 'Cải bắp xào tỏi' WHERE recipe_key = 'data07-v16-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Rửa sạch cải bắp, thái sợi vừa ăn rồi để ráo; tỏi băm nhỏ.'
  WHEN 2 THEN 'Phi thơm tỏi với chút dầu ăn trên lửa vừa.'
  WHEN 3 THEN 'Cho cải bắp vào xào nhanh tay trên lửa lớn 2–3 phút, nêm vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-v16-v1';

UPDATE recipes SET title = 'Đậu cô ve xào cà rốt' WHERE recipe_key = 'data07-v17-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Tước xơ đậu cô ve, cắt khúc vát; cà rốt thái sợi hoặc lát mỏng, tỏi băm nhỏ.'
  WHEN 2 THEN 'Phi thơm tỏi, cho cà rốt vào đảo 1–2 phút trước.'
  WHEN 3 THEN 'Thêm đậu cô ve vào xào đều 3–4 phút cho chín giòn, nêm vừa ăn.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-v17-v1';

UPDATE recipes SET title = 'Súp lơ xanh trắng hấp' WHERE recipe_key = 'data07-v18-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Tách súp lơ xanh và súp lơ trắng thành từng nhánh nhỏ vừa ăn, rửa sạch.'
  WHEN 2 THEN 'Đun sôi nước trong xửng hấp, xếp súp lơ vào xửng.'
  WHEN 3 THEN 'Hấp 4–5 phút đến khi súp lơ chín tới, giữ được độ giòn và màu sắc tươi.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-v18-v1';

UPDATE recipes SET title = 'Rau lang luộc' WHERE recipe_key = 'data07-v19-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Nhặt lấy ngọn và lá rau lang non, rửa sạch và để ráo.'
  WHEN 2 THEN 'Đun sôi nồi nước với vài hạt muối.'
  WHEN 3 THEN 'Thả rau lang vào luộc 2–3 phút cho chín tới, vớt ra đĩa dùng nóng.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-v19-v1';

UPDATE recipes SET title = 'Đậu bắp hấp gừng' WHERE recipe_key = 'data07-v20-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Rửa sạch đậu bắp, cắt bỏ phần cuống cứng; gừng thái sợi mảnh.'
  WHEN 2 THEN 'Xếp đậu bắp vào đĩa, rải gừng sợi lên trên.'
  WHEN 3 THEN 'Hấp cách thủy khoảng 5 phút đến khi đậu bắp chín mềm vừa.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-v20-v1';

UPDATE recipes SET title = 'Cháo gà gạo tẻ' WHERE recipe_key = 'data07-b21-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Vo sạch gạo tẻ; ức gà rửa sạch, gừng thái lát, hành lá và rau mùi thái nhỏ.'
  WHEN 2 THEN 'Nấu gạo với nước và ức gà trên lửa nhỏ đến khi gạo nhừ thành cháo và gà chín.'
  WHEN 3 THEN 'Vớt gà ra xé sợi, cho lại vào nồi cháo, nêm vừa ăn và rắc hành mùi.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-b21-v1';

UPDATE recipes SET title = 'Cháo thịt bằm ngô' WHERE recipe_key = 'data07-b22-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Vo gạo; băm nhỏ thịt nạc vai, tách hạt ngô ngọt, thái hạt lựu cà rốt và hành lá.'
  WHEN 2 THEN 'Nấu gạo với nước đến khi hạt gạo nở mềm, cho ngô và cà rốt vào nấu cùng.'
  WHEN 3 THEN 'Thêm thịt bằm vào khuấy đều cho chín tơi, nêm gia vị vừa ăn và rắc hành lá.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-b22-v1';

UPDATE recipes SET title = 'Cháo đậu đỏ azuki' WHERE recipe_key = 'data07-b23-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Rửa sạch đậu đỏ azuki, ngâm nước sạch khoảng 1–2 giờ rồi chắt bỏ nước ngâm.'
  WHEN 2 THEN 'Ninh đậu đỏ với nước trước 20 phút cho mềm bớt.'
  WHEN 3 THEN 'Cho gạo vào nấu cùng trên lửa nhỏ đến khi cháo và đậu chín nhừ.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-b23-v1';

UPDATE recipes SET title = 'Cháo đậu xanh rau bina' WHERE recipe_key = 'data07-b24-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Vo sạch gạo và đậu xanh nguyên hạt; rửa sạch rau bina và thái nhỏ.'
  WHEN 2 THEN 'Nấu gạo và đậu xanh với nước trên lửa nhỏ đến khi chín nhừ thành cháo.'
  WHEN 3 THEN 'Cho rau bina vào khuấy đều 1–2 phút, nêm nhẹ gia vị rồi tắt bếp.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-b24-v1';

UPDATE recipes SET title = 'Cơm sáng trứng cút xào rau củ' WHERE recipe_key = 'data07-b25-v1';
UPDATE recipe_steps s JOIN recipes r ON r.id = s.recipe_id SET s.instruction = CASE s.step_number
  WHEN 1 THEN 'Nấu chín cơm trắng; thái hạt lựu cà rốt, ớt chuông và dưa chuột.'
  WHEN 2 THEN 'Đánh tan trứng cút, chiên chín tơi rồi để riêng.'
  WHEN 3 THEN 'Xào nhanh rau củ cho chín tới, cho trứng cút vào đảo đều và dùng kèm cơm nóng.'
  ELSE s.instruction END WHERE r.recipe_key = 'data07-b25-v1';

COMMIT;
