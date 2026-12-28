const {chromium}=require('playwright'),assert=require('node:assert/strict');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const page=await browser.newPage({viewport:{width:360,height:760}});
  page.setDefaultTimeout(4000);
  await page.addInitScript(()=>window.Diary={
   load:()=> '[]',showEditorKeyboard:()=>window.keyboard=true,hideEditorKeyboard:()=>window.keyboard=false,
   saveFavoriteActivities:()=> 'ok'
  });
  await page.route('http://localhost/index.html',r=>r.fulfill({path:'assets/index.html'}));
  await page.goto('http://localhost/index.html');
  await page.evaluate(()=>openEditor());
  assert.ok(await page.evaluate(()=>window.keyboard));
  await page.click('[aria-label="추가 활동"]');
  assert.ok(!await page.evaluate(()=>window.keyboard));
  await page.click('.activityPanelHead button');
  await page.click('.favGrid [data-id="running"]');
  const cells=page.locator('.favGrid.selected button');
  assert.equal(await cells.count(),3);
  const a=await cells.first().boundingBox(),b=await cells.last().boundingBox();
  await page.mouse.move(a.x+10,a.y+10);
  await page.mouse.down();await page.waitForTimeout(500);
  await page.mouse.move(b.x+10,b.y+10);await page.mouse.up();
  assert.deepEqual(await page.evaluate(()=>favoriteActivities),['heart','running','drink']);
  await page.mouse.click(2,2);
  assert.ok(!await page.isVisible('#favoriteDialog'));
  await page.click('#edText');
  assert.ok(await page.evaluate(()=>window.keyboard));
  assert.ok(!await page.isVisible('#activityGrid'));
  await page.evaluate(()=>$('deleteDialog').showModal());
  await page.mouse.click(2,2);
  assert.ok(await page.isVisible('#deleteDialog'));
  console.log('PASS v0.2.4 keyboard, long press reorder, outside tap and delete protection');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
