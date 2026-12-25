const fs = require('node:fs');
const { describe, it, before, after, beforeEach } = require('node:test');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require('@firebase/rules-unit-testing');
const { doc, getDoc, setDoc, deleteDoc, serverTimestamp } = require('firebase/firestore');

const PROJECT_ID = 'gen-lang-client-0372827706';
const DATABASE_ID = 'ai-studio-android-nescaffe-ccd8e7db-d576-4bf8-9fdf-bc06ad42d9e8';
const [HOST, PORT] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');

let testEnv;

function validDayDoc(dayId = '2026-12-18') {
  return {
    businessDate: dayId,
    orders: [],
    expenses: [],
    appVersion: '1.0',
    orderCount: 1,
    omzetTotal: 15000,
    updatedAt: serverTimestamp()
  };
}

function validMainConfig() {
  return {
    schemaVersion: 4,
    boothName: 'Nescaffee',
    cutoffHour: 4,
    stockEnabled: true,
    hppEnabled: true,
    kasEnabled: true,
    kasStartAtMillis: 1700000000000,
    payrollEnabled: true,
    payrollRounding: 'TIDAK',
    lowStockCupThreshold: 5,
    categories: [],
    menuItems: [],
    variantGroups: [],
    variantOptions: [],
    menuItemVariantGroups: [],
    ingredients: [],
    recipeLines: [],
    defaultCupIngredients: [],
    variantOptionIngredients: [],
    employees: [],
    updatedAt: serverTimestamp()
  };
}

function validStockDayDoc(businessDate = '2026-12-18') {
  return {
    businessDate,
    movements: [],
    movementCount: 0,
    partIndex: 1,
    partCount: 1,
    appVersion: '1.0',
    updatedAt: serverTimestamp()
  };
}

function validKasDayDoc(businessDate = '2026-12-18') {
  return {
    businessDate,
    entries: [],
    entryEdits: [],
    entryCount: 0,
    partIndex: 1,
    partCount: 1,
    appVersion: '1.0',
    updatedAt: serverTimestamp()
  };
}

function validPayrollDayDoc(businessDate = '2026-12-18') {
  return {
    businessDate,
    payouts: [],
    adjustments: [],
    payoutCount: 0,
    partIndex: 1,
    partCount: 1,
    appVersion: '1.0',
    updatedAt: serverTimestamp()
  };
}

function validQrisConfig() {
  return {
    imageBase64: 'AAAA',
    mimeType: 'image/webp',
    sizeBytes: 3,
    updatedAt: serverTimestamp()
  };
}

describe('Nescaffee POS Firestore Security Rules', () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: HOST,
        port: Number(PORT),
        databaseId: DATABASE_ID,
        rules: fs.readFileSync('firestore.rules', 'utf8')
      }
    });
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  it('denies unauthenticated access and access outside users/{uid}', async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
    await assertFails(getDoc(doc(anonDb, 'users/uidA/days/2026-12-18')));
    await assertFails(getDoc(doc(anonDb, 'users/uidA/stock_days/2026-12-18')));
    await assertFails(getDoc(doc(anonDb, 'users/uidA/kas_days/2026-12-18')));
    await assertFails(getDoc(doc(anonDb, 'users/uidA/payroll_days/2026-12-18')));
    await assertFails(setDoc(doc(anonDb, 'users/uidA/config/main'), validMainConfig()));

    const userA = testEnv.authenticatedContext('uidA').firestore(DATABASE_ID);
    await assertFails(setDoc(doc(userA, 'public/anything'), { ok: true }));
    await assertFails(getDoc(doc(userA, 'users/uidB/config/main')));
    await assertFails(setDoc(doc(userA, 'users/uidB/days/2026-12-18'), validDayDoc()));
    await assertFails(setDoc(doc(userA, 'users/uidB/stock_days/2026-12-18'), validStockDayDoc()));
    await assertFails(setDoc(doc(userA, 'users/uidB/kas_days/2026-12-18'), validKasDayDoc()));
    await assertFails(setDoc(doc(userA, 'users/uidB/payroll_days/2026-12-18'), validPayrollDayDoc()));
  });

  it('allows owner to read/write valid days, stock_days, kas_days, payroll_days and config docs and blocks deletes', async () => {
    const userA = testEnv.authenticatedContext('uidA').firestore(DATABASE_ID);
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/days/2026-12-18'), {
      ...validDayDoc(),
      orderPayments: [],
      orderEdits: []
    }));
    await assertSucceeds(getDoc(doc(userA, 'users/uidA/days/2026-12-18')));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/stock_days/2026-12-18'), validStockDayDoc()));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/stock_days/2026-12-18_p2'), {
      ...validStockDayDoc(),
      partIndex: 2,
      partCount: 2
    }));
    await assertSucceeds(getDoc(doc(userA, 'users/uidA/stock_days/2026-12-18')));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/kas_days/2026-12-18'), validKasDayDoc()));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/kas_days/2026-12-18_p2'), {
      ...validKasDayDoc(),
      partIndex: 2,
      partCount: 2
    }));
    await assertSucceeds(getDoc(doc(userA, 'users/uidA/kas_days/2026-12-18')));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/payroll_days/2026-12-18'), validPayrollDayDoc()));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/payroll_days/2026-12-18_p2'), {
      ...validPayrollDayDoc(),
      partIndex: 2,
      partCount: 2
    }));
    await assertSucceeds(getDoc(doc(userA, 'users/uidA/payroll_days/2026-12-18')));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/config/main'), validMainConfig()));
    await assertSucceeds(setDoc(doc(userA, 'users/uidA/config/qris'), validQrisConfig()));

    await assertFails(deleteDoc(doc(userA, 'users/uidA/days/2026-12-18')));
    await assertFails(deleteDoc(doc(userA, 'users/uidA/stock_days/2026-12-18')));
    await assertFails(deleteDoc(doc(userA, 'users/uidA/kas_days/2026-12-18')));
    await assertFails(deleteDoc(doc(userA, 'users/uidA/payroll_days/2026-12-18')));
    await assertFails(setDoc(doc(userA, 'users/uidA/days/bad-date'), validDayDoc('bad-date')));
    await assertFails(setDoc(doc(userA, 'users/uidA/stock_days/bad-date'), validStockDayDoc('bad-date')));
    await assertFails(setDoc(doc(userA, 'users/uidA/kas_days/bad-date'), validKasDayDoc('bad-date')));
    await assertFails(setDoc(doc(userA, 'users/uidA/payroll_days/bad-date'), validPayrollDayDoc('bad-date')));
    await assertFails(setDoc(doc(userA, 'users/uidA/config/qris'), {
      ...validQrisConfig(),
      sizeBytes: 600000
    }));
  });
});
