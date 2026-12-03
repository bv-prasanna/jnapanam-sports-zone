import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
const source=p=>readFile(new URL('../'+p,import.meta.url),'utf8');

test('shop checkout displays order recorded and payment due, even after refresh',async()=>{
 const shop=await source('app/shop/page.tsx');
 assert.match(shop,/const placed=await api<Order>\("\/api\/v1\/commerce\/checkout"/);
 assert.match(shop,/const refreshed=await load\(true\)/);
 assert.match(shop,/Payment is due /);
 assert.match(shop,/at pickup\./);
 assert.match(shop,/Check My Orders before placing another order/);
});

test('website booking payment success occurs only after verification, not browser return',async()=>{
 const page=await source('app/dashboard/page.tsx');
 assert.match(page,/Payment not confirmed for booking/);
 assert.match(page,/result=`Payment successful./);
 assert.match(page,/setMessageKind\("error"\);setMessage\(warning\)/);
});

test('backend payment notification is emitted after verification has marked payment paid',async()=>{
 const service=await readFile(new URL('../../backend/src/main/java/com/jnapanam/sportszone/payment/service/PaymentService.java',import.meta.url),'utf8');
 assert.ok(service.indexOf('order.paid(request.providerPaymentId());')<service.indexOf('notificationService.payment(userId, order.getReceiptNumber()'));
 assert.match(service,/payment\.failed \/ payment\.authorized \/ order\.paid/);
});

test('cart mutations distinguish successful write from failed totals refresh',async()=>{
 const shop=await source('app/shop/page.tsx');
 const css=await source('app/shop/shop.module.css');
 assert.match(shop,/Item added, but cart totals could not refresh/);
 assert.match(shop,/Item removed, but cart totals could not refresh/);
 assert.match(shop,/messageKind==="error"\?"alert":"status"/);
 for(const cls of ['messageSuccess','messageWarning','messageError'])assert.ok(css.includes('.'+cls));
});

test('shop settings remain usable when public product catalogue temporarily fails',async()=>{
 const shop=await source('app/shop/page.tsx');
 assert.match(shop,/const s=await api<Settings>\("\/api\/v1\/commerce\/settings"\)/);
 assert.match(shop,/const p=await api<Product\[]>\("\/api\/v1\/commerce\/products"\)/);
 assert.match(shop,/setProductsError\(errorText\(e\)\)/);
 assert.match(shop,/Your shop is available, but your cart or order history could not be refreshed/);
 assert.match(shop,/Retry catalogue/);
 assert.match(shop,/!productsError&&!loading/);
});

test('shop checkout supports configured delivery with a validated saved/editable address',async()=>{
 const shop=await source('app/shop/page.tsx');
 const css=await source('app/shop/shop.module.css');
 assert.match(shop,/settings\.deliveryEnabled/);
 assert.match(shop,/fulfilmentType,paymentMethod:"PAY_AT_PICKUP"/);
 assert.match(shop,/Enter the complete delivery address before placing your order/);
 for(const field of ['addressLine','city','state','postalCode'])assert.ok(shop.includes(field));
 assert.match(shop,/settings\.deliveryFeePaise/);
 assert.match(shop,/taxEstimatePaise/);
 assert.match(css,/\.deliveryFields/);
 assert.match(css,/\.fulfilment/);
});

test('delivery checkout uses facility collection semantics and validates a six-digit PIN',async()=>{
 const shop=await source('app/shop/page.tsx');
 assert.match(shop,/Payment is due .*at the facility before delivery/);
 assert.match(shop,/Place delivery order · pay at facility/);
 assert.match(shop,/replace\(\/\\D\/g,""\)\.slice\(0,6\)/);
 assert.match(shop,/if\(settings&&!settings\.deliveryEnabled\)setFulfilmentType\("PICKUP"\)/);
});

test('admin operator assignments announce save feedback and failures accessibly',async()=>{
 const page=await source('app/admin/operator-assignments/page.tsx');
 assert.match(page,/<div className=\{styles\.error\} role="alert">\{error\}<\/div>/);
 assert.match(page,/<div className=\{styles\.success\} role="status" aria-live="polite">\{notice\}<\/div>/);
});

test('admin user management announces save and role updates accessibly',async()=>{
 const page=await source('app/admin/users/page.tsx');
 assert.match(page,/<div className=\{styles\.notice\} role="status" aria-live="polite">\{notice\}<\/div>/);
 assert.match(page,/<div className=\{styles\.error\} role="alert">\{error\}<\/div>/);
});

test('shop counter announces payment, fulfilment and return outcomes accessibly',async()=>{
 const page=await source('app/shop-counter/page.tsx');
 assert.match(page,/<div className=\{styles\.error\} role="alert">\{error\}<\/div>/);
 assert.match(page,/<div className=\{styles\.success\} role="status" aria-live="polite">\{notice\}<\/div>/);
});

test('account service form distinguishes successful save from validation or API errors',async()=>{
 const page=await source('app/account-services/page.tsx');
 assert.match(page,/role=\{messageRole\}/);
 assert.match(page,/messageRole==="alert"\?"assertive":"polite"/);
 assert.match(page,/setMessageRole\("alert"\)/);
 assert.match(page,/setMessageRole\("status"\)/);
});

test('contact enquiry prevents duplicate submits and announces success and failure',async()=>{
 const page=await source('app/contact/page.tsx');
 assert.match(page,/disabled=\{sending\}/);
 assert.match(page,/statusRole==="alert"\?"assertive":"polite"/);
 assert.match(page,/setStatusRole\("alert"\)/);
 assert.match(page,/Thank you\. Our team will contact you shortly\./);
});

test('front desk walk-in booking separates operational errors from success feedback',async()=>{
 const page=await source('app/operations/front-desk/page.tsx');
 assert.match(page,/role=\{msgRole\}/);
 assert.match(page,/msgRole==="alert"\?"assertive":"polite"/);
 assert.match(page,/setMsgRole\(.alert.\)/);
 assert.match(page,/Walk-in booking created:/);
});

test('coach growth assessments announce failed saves as errors',async()=>{
 const page=await source('app/admin/player-growth/page.tsx');
 assert.match(page,/role=\{resultRole\}/);
 assert.match(page,/resultRole==="alert"\?"assertive":"polite"/);
 assert.match(page,/setResultRole\("alert"\)/);
 assert.match(page,/Assessment saved\./);
});

test('forgot password prevents duplicate submissions and distinguishes result states',async()=>{
 const page=await source('app/forgot-password/page.tsx');
 assert.match(page,/disabled=\{busy\}/);
 assert.match(page,/role="status" aria-live="polite"/);
 assert.match(page,/role="alert"/);
});

test('admin commerce announces success politely and failures assertively',async()=>{
 const page=await source('app/admin/commerce/page.tsx');
 assert.match(page,/messageRole==="alert"\?"assertive":"polite"/);
 assert.match(page,/role=\{messageRole\}/);
 assert.match(page,/setMessageRole\("alert"\)/);
 assert.match(page,/setMessageRole\("status"\)/);
 assert.match(page,/Logo must be smaller than 1\.5 MB/);
});

test('profile save and upload outcomes use accessible status and alert roles',async()=>{
 const page=await source('app/profile/page.tsx');
 assert.match(page,/<div className=\{styles\.error\} role="alert" aria-live="assertive">\{error\}<\/div>/);
 assert.match(page,/<div className=\{styles\.success\} role="status" aria-live="polite">\{message\}<\/div>/);
});

test('admin booking explorer announces action results and errors accessibly',async()=>{
 const page=await source('app/admin/bookings/page.tsx');
 assert.match(page,/role="status" aria-live="polite">\{notice\}/);
 assert.match(page,/role="alert" aria-live="assertive">\{error\}/);
});

test('operations check-in, check-out and no-show actions provide accessible outcomes',async()=>{
 const page=await source('app/operations/page.tsx');
 const css=await source('app/operations/operations.module.css');
 assert.match(page,/role="status" aria-live="polite">\{notice\}/);
 assert.match(page,/role="alert" aria-live="assertive">\{error\}/);
 assert.match(page,/marked as no-show/);
 assert.match(page,/checked out successfully/);
 assert.match(page,/Customer checked in successfully:/);
 assert.match(css,/\.notice\{/);
});

test('admin verification announces review success and loading state',async()=>{
 const page=await source('app/admin/verification/page.tsx');
 assert.match(page,/role="status" aria-live="polite">\{notice\}/);
 assert.match(page,/role="alert" aria-live="assertive">\{error\}/);
 assert.match(page,/Loading verification documents/);
 assert.match(page,/disabled=\{loading\}/);
});
