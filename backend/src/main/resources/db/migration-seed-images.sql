-- 演示图片 seed：把运行库中已上传的真实对象键写回初始化数据。
-- 新环境按 schema → data → quality → extra-shops → 本文件 的顺序导入即可获得完整图片。
-- 幂等：按主键精确 UPDATE，重复执行结果相同。

-- 门店 Logo / 头图（101~107、112 已有真实图；108~111 保留 grad 占位）
UPDATE shop SET logo='shop/202611/8da2910f70f34ee6b56691ac1a96f3ed.jpg', header_img='header/202611/61b7ade82c7941f0a0a44c615dfdf039.jpg' WHERE id=101;
UPDATE shop SET logo='shop/202611/58c0fdfe1a7f43e3b03662bc98d97ff0.jpg', header_img='header/202611/074566debc524f619e08e0418b2755fd.jpg' WHERE id=102;
UPDATE shop SET logo='shop/202611/b9155d18a11044869fea876fd26a34bb.jpg', header_img='header/202611/a8f25c242cb146ff90c0def0deca23f1.jpg' WHERE id=103;
UPDATE shop SET logo='shop/202611/4a7e44e39d44429ca1cc14cdec46c462.jpg', header_img='header/202611/7606b18abc384c4a9e84e535721e7527.jpg' WHERE id=104;
UPDATE shop SET logo='shop/202611/356a1aec81994e24b83001628902c732.jpg', header_img='header/202611/08381849c7304e548ca490793eb8db90.jpg' WHERE id=105;
UPDATE shop SET logo='shop/202611/350123f506534fb3a1d98063e68af60f.jpg', header_img='header/202611/850eed5e49d344bcb45529e5df8872e5.jpg' WHERE id=106;
UPDATE shop SET logo='shop/202611/d0be4764b5784a9e98368b061a48de96.jpg', header_img='header/202611/1e3692e2e71545d69804925e23de375a.jpg' WHERE id=107;
UPDATE shop SET logo='header/202611/0ec18ccb37e945d49d6bfcd65bc93fa1.jpg', header_img='header/202611/0ec18ccb37e945d49d6bfcd65bc93fa1.jpg' WHERE id=112;

-- 菜品图（逐 id 精确绑定对象键）
UPDATE dish SET image='dish/202611/849c9e627e1b4ae1b9ad6495066254d1.jpg' WHERE id=301;
UPDATE dish SET image='dish/202611/b1290db3ad254a46bdb6e34e26a7bbb8.jpg' WHERE id=302;
UPDATE dish SET image='dish/202611/b77afbd2ccdd4ffabe7ec894505541c2.jpg' WHERE id=303;
UPDATE dish SET image='dish/202611/c4311c5cf86a42019bc83107241cd3c3.jpg' WHERE id=304;
UPDATE dish SET image='dish/202611/279f5c7b8d0746f6a8e5357de6cc90eb.jpg' WHERE id=305;
UPDATE dish SET image='dish/202611/b280fbe417cc479f91a9905dbdb1d71e.jpg' WHERE id=306;
UPDATE dish SET image='dish/202611/c592de2cc68e408291167c73387c7b87.jpg' WHERE id=307;
UPDATE dish SET image='dish/202611/f7a551d0dae547e2b8576ac4ca006c9c.jpg' WHERE id=321;
UPDATE dish SET image='dish/202611/673bdfa2af8549b4a8a0cc7810eb7319.jpg' WHERE id=322;
UPDATE dish SET image='dish/202611/be2194fa7fa249e0ba71fa60af8cce45.jpg' WHERE id=323;
UPDATE dish SET image='dish/202611/7e03d589fa86478cb335b13d26105d02.jpg' WHERE id=324;
UPDATE dish SET image='dish/202611/b95afa71c0814d62aacece9c7a79ce27.jpg' WHERE id=325;
UPDATE dish SET image='dish/202611/14d99ca9c77f4b3e8b20b4cf2c621dd8.jpg' WHERE id=341;
UPDATE dish SET image='dish/202611/b50c01d5918d4128bac442a2208705be.jpg' WHERE id=342;
UPDATE dish SET image='dish/202611/c005b6a147964377b0446811ebd0aced.jpg' WHERE id=343;
UPDATE dish SET image='dish/202611/c88f614c43f94661ac4be3aeabaf0ce1.jpg' WHERE id=344;
UPDATE dish SET image='dish/202611/1bc44826f9a042af83c791c73ce17986.jpg' WHERE id=345;
UPDATE dish SET image='dish/202611/be8ac031ebe748a9bb384c6e25513022.jpg' WHERE id=346;
UPDATE dish SET image='dish/202611/61aa7dc223f14b749a15e59581e70de9.jpg' WHERE id=361;
UPDATE dish SET image='dish/202611/8d2ad55ca80e49f4bac971930980dcc6.jpg' WHERE id=362;
UPDATE dish SET image='dish/202611/a0ec3ba13220432c921aee5e963e7e90.jpg' WHERE id=363;
UPDATE dish SET image='dish/202611/9b647d17bed34adc977780376688ac4f.jpg' WHERE id=364;
UPDATE dish SET image='dish/202611/e24074ddec27445e8bf28c2339f462ec.jpg' WHERE id=365;
UPDATE dish SET image='dish/202611/4f382f34e2b540b3ae58d33b80021f1e.jpg' WHERE id=381;
UPDATE dish SET image='dish/202611/14d99ca9c77f4b3e8b20b4cf2c621dd8.jpg' WHERE id=382;
UPDATE dish SET image='dish/202611/b88d1413841949b8940690d495747dce.jpg' WHERE id=383;
UPDATE dish SET image='dish/202611/926f892224784548993d9600866c8dd9.jpg' WHERE id=384;
UPDATE dish SET image='dish/202611/54bc3116cfc2414284297012acdfea34.jpg' WHERE id=385;
UPDATE dish SET image='dish/202611/b7810e1766d04173be18824161c818a7.jpg' WHERE id=386;
UPDATE dish SET image='dish/202611/85993981d5824f43bd2e4032e87b0fec.jpg' WHERE id=391;
UPDATE dish SET image='dish/202611/a6ad2322a4d54ae3a140c0de6debd662.jpg' WHERE id=392;
UPDATE dish SET image='dish/202611/3a33a6a457aa4c63a424934bd40868e5.jpg' WHERE id=393;
UPDATE dish SET image='dish/202611/c7c74e220ad542828c28a85a32ce5ac4.jpg' WHERE id=394;
UPDATE dish SET image='dish/202611/fce914024fa8441c8c7b48003bdcad3e.jpg' WHERE id=401;
UPDATE dish SET image='dish/202611/ec97453b872843cd9485b2e21d9d949a.jpg' WHERE id=402;
UPDATE dish SET image='dish/202611/4d75cdd3808443d6a6d25ae163d0e3bd.jpg' WHERE id=403;
UPDATE dish SET image='dish/202611/f5f97973ec6a49f09fcd1efa1cdc7418.jpg' WHERE id=404;
UPDATE dish SET image='dish/202611/46a8fc33849a4e938ed5f6a987ca9de5.jpg' WHERE id=405;
UPDATE dish SET image='dish/202611/5bfbec81b6d2467688e66dfe56521875.jpg' WHERE id=406;
UPDATE dish SET image='dish/202611/9381b754e67c45db83d51e80bb829289.jpg' WHERE id=421;
UPDATE dish SET image='dish/202611/d299cd085376490a882e2a79a1931900.jpg' WHERE id=422;
UPDATE dish SET image='dish/202611/67e777b7c6c94c91a11cf6efe8aac59d.jpg' WHERE id=423;
UPDATE dish SET image='dish/202611/9e982157b49441ac8373ecd094ee3fdd.jpg' WHERE id=424;
UPDATE dish SET image='dish/202611/e8b00e7a668e4a44aef9f2f0a49b6947.jpg' WHERE id=425;
UPDATE dish SET image='dish/202611/e0ef8f26f07d41138693f915a3abc5af.jpg' WHERE id=426;
UPDATE dish SET image='dish/202611/d2539eb98298493d81c14757194e5d04.jpg' WHERE id=441;
UPDATE dish SET image='dish/202611/b8794da3dbdc46d4885c69bf6de5966b.jpg' WHERE id=442;
UPDATE dish SET image='dish/202611/f8dfbb6a39924099aa28047cb2a75705.jpg' WHERE id=443;
UPDATE dish SET image='dish/202611/5f28c2cde9564f2593bfd47e0362b088.jpg' WHERE id=444;
UPDATE dish SET image='dish/202611/d5ca8944cd9142a58e19be86cd4e0090.jpg' WHERE id=445;
UPDATE dish SET image='dish/202611/0d45b55596e64b2d8e50ab9b9afdc5a3.jpg' WHERE id=446;
UPDATE dish SET image='dish/202611/3220dbc262604d10815f48a2e00475a1.jpg' WHERE id=461;
UPDATE dish SET image='dish/202611/5cd7a8f38dd2476388081bb561b56c9d.jpg' WHERE id=462;
UPDATE dish SET image='dish/202611/29994eaa45eb45bdbba5dc83b7fd2a7b.jpg' WHERE id=463;
UPDATE dish SET image='dish/202611/f7b080b0869744e7a9b149fd8069aa90.jpg' WHERE id=464;
UPDATE dish SET image='dish/202611/ef316f3e1d784d55bff9e70bf1f1b865.jpg' WHERE id=465;
UPDATE dish SET image='dish/202611/649fd3159519470788668bf8c162ddb3.jpg' WHERE id=466;
UPDATE dish SET image='dish/202611/0a468fda300a427e946a30674c24bc67.jpg' WHERE id=481;
UPDATE dish SET image='dish/202611/489dda50b12044a3b8cd3047f0bfba82.jpg' WHERE id=482;
UPDATE dish SET image='dish/202611/2d7774d2f6cb4e5c93fc8285fbf5e81a.jpg' WHERE id=483;
UPDATE dish SET image='dish/202611/b9536e668b734ff39b6d676bf976bfd3.jpg' WHERE id=484;
UPDATE dish SET image='dish/202611/f5adad1fe4bc46bd9837a905eedd6545.jpg' WHERE id=485;
UPDATE dish SET image='dish/202611/c84da8c4337147c38689e8d05f4a57d4.jpg' WHERE id=486;

-- 门店 108 老街砂锅居·炖菜：Logo（头图仍为 grad-6 占位）
UPDATE shop SET logo='shop/202611/275e9348f8e84a50846fb050e69c0ca7.jpg' WHERE id=108;

-- 门店 108 老街砂锅居·炖菜：头图
UPDATE shop SET header_img='header/202611/8d60e7a5bd94420ab1932fbc248ec176.jpg' WHERE id=108;

-- 门店 109 江南面馆·手工面：头图与 Logo
UPDATE shop SET header_img='header/202611/e530c719a202469d909d5bd8d47e67cf.jpg', logo='shop/202611/f9cb922d0f72400a934ffddccad0600c.jpg' WHERE id=109;

-- 门店 110 轻食研究所·低卡：头图与 Logo
UPDATE shop SET header_img='header/202611/09748f260385463189e596f35abbca21.jpg', logo='shop/202611/e23dee440e12468c85b64e77990164e2.jpg' WHERE id=110;

-- 门店 111 炉端烧·日式烧肉：头图与 Logo
UPDATE shop SET header_img='header/202611/eee76730c1af4ccdb7ec9c4ff30332d6.jpg', logo='shop/202611/c1e48f4edba44cadb5f04bcceb3fbafa.jpg' WHERE id=111;

-- 门店 105 玫瑰情缘·鲜花店的 8 个商品图（对象键在 seed-images 中，见 migration-flower-shop.sql）
UPDATE dish SET image='dish/202611/flower501.jpg' WHERE id=504;
UPDATE dish SET image='dish/202611/flower502.jpg' WHERE id=503;
UPDATE dish SET image='dish/202611/flower503.jpg' WHERE id=507;
UPDATE dish SET image='dish/202611/flower504.jpg' WHERE id=505;
UPDATE dish SET image='dish/202611/flower505.jpg' WHERE id=502;
UPDATE dish SET image='dish/202611/flower506.jpg' WHERE id=501;
UPDATE dish SET image='dish/202611/flower507.jpg' WHERE id=506;
UPDATE dish SET image='dish/202611/flower508.jpg' WHERE id=508;
