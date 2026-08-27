#import "RZPNativePluginRegistry.h"

@interface RZPNativePluginRegistry ()
@property (nonatomic, strong) NSLock *lock;
@property (nonatomic, strong) NSMutableDictionary<NSString *, id<RZPExternalPaymentEntity>> *externalPaymentEntities;
@property (nonatomic, strong, nullable) id<RZPAmazonPayAdapter> registeredAmazonPayAdapter;
@property (nonatomic, strong, nullable) id<RZPUPITurboAdapter> registeredUPITurboAdapter;
@end

static void RZPDestroyPluginIfSupported(id plugin)
{
  if (plugin == nil) {
    return;
  }
  dispatch_block_t destroy = ^{
    if ([plugin respondsToSelector:@selector(destroy)]) {
      @try {
        [plugin destroy];
      } @catch (__unused NSException *exception) {
      }
    }
  };
  if (NSThread.isMainThread) {
    destroy();
  } else {
    dispatch_sync(dispatch_get_main_queue(), destroy);
  }
}

static BOOL RZPArrayContainsIdenticalObject(NSArray *objects, id candidate)
{
  for (id object in objects) {
    if (object == candidate) {
      return YES;
    }
  }
  return NO;
}

@implementation RZPNativePluginRegistry

+ (instancetype)sharedRegistry
{
  static RZPNativePluginRegistry *registry;
  static dispatch_once_t onceToken;
  dispatch_once(&onceToken, ^{
    registry = [RZPNativePluginRegistry new];
  });
  return registry;
}

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _lock = [NSLock new];
    _externalPaymentEntities = [NSMutableDictionary new];
  }
  return self;
}

- (void)registerExternalPaymentEntity:(id<RZPExternalPaymentEntity>)entity forID:(NSString *)entityID
{
  if (entity == nil || entityID.length == 0) {
    return;
  }
  [self.lock lock];
  id<RZPExternalPaymentEntity> displaced = self.externalPaymentEntities[entityID];
  self.externalPaymentEntities[entityID] = entity;
  BOOL displacedStillRegistered = RZPArrayContainsIdenticalObject(
      self.externalPaymentEntities.allValues, displaced);
  [self.lock unlock];
  if (displaced != entity && !displacedStillRegistered) {
    RZPDestroyPluginIfSupported(displaced);
  }
}

- (void)unregisterExternalPaymentEntityForID:(NSString *)entityID
{
  [self.lock lock];
  id<RZPExternalPaymentEntity> entity = self.externalPaymentEntities[entityID ?: @""];
  [self.externalPaymentEntities removeObjectForKey:entityID ?: @""];
  BOOL entityStillRegistered = RZPArrayContainsIdenticalObject(
      self.externalPaymentEntities.allValues, entity);
  [self.lock unlock];
  if (!entityStillRegistered) {
    RZPDestroyPluginIfSupported(entity);
  }
}

- (id<RZPExternalPaymentEntity>)externalPaymentEntityForID:(NSString *)entityID
{
  [self.lock lock];
  id<RZPExternalPaymentEntity> entity = self.externalPaymentEntities[entityID ?: @""];
  [self.lock unlock];
  return entity;
}

- (void)registerAmazonPayAdapter:(id<RZPAmazonPayAdapter>)adapter
{
  if (adapter == nil) {
    return;
  }
  [self.lock lock];
  id<RZPAmazonPayAdapter> displaced = self.registeredAmazonPayAdapter;
  self.registeredAmazonPayAdapter = adapter;
  [self.lock unlock];
  if (displaced != adapter) {
    RZPDestroyPluginIfSupported(displaced);
  }
}

- (void)unregisterAmazonPayAdapter
{
  [self.lock lock];
  id<RZPAmazonPayAdapter> adapter = self.registeredAmazonPayAdapter;
  self.registeredAmazonPayAdapter = nil;
  [self.lock unlock];
  RZPDestroyPluginIfSupported(adapter);
}

- (id<RZPAmazonPayAdapter>)amazonPayAdapter
{
  [self.lock lock];
  id<RZPAmazonPayAdapter> adapter = self.registeredAmazonPayAdapter;
  [self.lock unlock];
  return adapter;
}

- (void)registerUPITurboAdapter:(id<RZPUPITurboAdapter>)adapter
{
  if (adapter == nil) {
    return;
  }
  [self.lock lock];
  id<RZPUPITurboAdapter> displaced = self.registeredUPITurboAdapter;
  self.registeredUPITurboAdapter = adapter;
  [self.lock unlock];
  if (displaced != adapter) {
    RZPDestroyPluginIfSupported(displaced);
  }
}

- (void)unregisterUPITurboAdapter
{
  [self.lock lock];
  id<RZPUPITurboAdapter> adapter = self.registeredUPITurboAdapter;
  self.registeredUPITurboAdapter = nil;
  [self.lock unlock];
  RZPDestroyPluginIfSupported(adapter);
}

- (id<RZPUPITurboAdapter>)upiTurboAdapter
{
  [self.lock lock];
  id<RZPUPITurboAdapter> adapter = self.registeredUPITurboAdapter;
  [self.lock unlock];
  return adapter;
}

- (void)invalidate
{
  [self.lock lock];
  NSMutableArray<id<RZPExternalPaymentEntity>> *externalEntities = [NSMutableArray new];
  for (id<RZPExternalPaymentEntity> entity in self.externalPaymentEntities.allValues) {
    if (!RZPArrayContainsIdenticalObject(externalEntities, entity)) {
      [externalEntities addObject:entity];
    }
  }
  id<RZPAmazonPayAdapter> amazonAdapter = self.registeredAmazonPayAdapter;
  id<RZPUPITurboAdapter> turboAdapter = self.registeredUPITurboAdapter;
  [self.externalPaymentEntities removeAllObjects];
  self.registeredAmazonPayAdapter = nil;
  self.registeredUPITurboAdapter = nil;
  [self.lock unlock];

  for (id<RZPExternalPaymentEntity> entity in externalEntities) {
    RZPDestroyPluginIfSupported(entity);
  }
  RZPDestroyPluginIfSupported(amazonAdapter);
  RZPDestroyPluginIfSupported(turboAdapter);
}

@end
