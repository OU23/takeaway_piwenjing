-- 门店 105「玫瑰情缘·鲜花店」演示商品数据
-- 原 data.sql 只建了门店记录，没有分类和商品，导致门店页菜品列表为空（显示"已经到底了"）。
-- 本脚本幂等：先按 shop_id 清理旧分类/商品，再重建；图片对象键由 migration-seed-images.sql 绑定。
-- 执行顺序：schema → data → ... → migration-seed-images.sql → migration-delivery-proof.sql → 本文件
-- 商品图片 flower501~508 随代码放在 seed-images/dish/202611/，由 SeedImageInitializer 启动时补传。

DELETE FROM dish WHERE shop_id = 105;
DELETE FROM dish_category WHERE shop_id = 105;

INSERT INTO dish_category (id, shop_id, name, sort) VALUES
(311, 105, '鲜花花束', 1),
(312, 105, '单支鲜花', 2),
(313, 105, '特惠组合', 3);

INSERT INTO dish (id, shop_id, category_id, name, description, image, price, origin_price,
                  month_sales, stock, sold_out, status, tags, sort) VALUES
(501, 105, 311, '红玫瑰花束·11朵', '云南基地直供红玫瑰，11朵配绿叶白纱，现包现送',
 'dish/202611/flower506.jpg', 19900, 25800, 326, 200, 0, 'ON_SALE', '招牌,热销', 1),
(502, 105, 311, '香槟玫瑰花束·19朵', '淡香槟色玫瑰配尤加利叶，高级灰包装，表白首选',
 'dish/202611/flower505.jpg', 29900, 36800, 218, 150, 0, 'ON_SALE', '招牌', 2),
(503, 105, 311, '粉康乃馨花束·18朵', '淡粉与浅紫康乃馨，牛皮纸包装，送母亲与师长',
 'dish/202611/flower502.jpg', 12800, 16800, 412, 200, 0, 'ON_SALE', '热销', 3),
(504, 105, 311, '白百合花束·6朵', '白百合配花苞与绿叶，白纱包装，清雅祝福',
 'dish/202611/flower501.jpg', 15800, 19800, 186, 120, 0, 'ON_SALE', NULL, 4),
(505, 105, 311, '向日葵花束·9朵', '金黄向日葵配满天星，牛皮纸包装，元气满满',
 'dish/202611/flower504.jpg', 13800, 17800, 274, 180, 0, 'ON_SALE', '新品', 5),
(506, 105, 312, '单支红玫瑰', '单支红玫瑰配满天星，红色缎带捆扎，随手小浪漫',
 'dish/202611/flower507.jpg', 2900, 3900, 986, 999, 0, 'ON_SALE', '热销', 1),
(507, 105, 312, '粉色满天星', '淡粉与白色满天星，透明玻璃纸包装，清新耐看',
 'dish/202611/flower503.jpg', 3900, 4900, 521, 500, 0, 'ON_SALE', NULL, 2),
(508, 105, 313, '混合鲜花束·限量特惠', '红玫瑰、粉康乃馨、黄百合与小雏菊混搭，彩色牛皮纸包装',
 'dish/202611/flower508.jpg', 16800, 26800, 143, 80, 0, 'ON_SALE', '新品,限时', 1);
