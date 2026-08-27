#import <Foundation/Foundation.h>

#import "../lifecycle/RZPSettlement.h"
#import "../plugins/RZPNativePluginRegistry.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPUPITurboPendingOperation : NSObject

@property (nonatomic, strong, readonly) RZPSettlement *settlement;
@property (nonatomic, strong, readonly) id<RZPUPITurboAdapter> adapter;
@property (nonatomic, strong, readonly, nullable) NSNumber *initializedAfterSuccess;

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                           adapter:(id<RZPUPITurboAdapter>)adapter
            initializedAfterSuccess:(nullable NSNumber *)initializedAfterSuccess
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;
- (void)installTimeoutCancellation:(dispatch_block_t)cancelTimeout;
- (void)cancelTimeout;

@end

NS_ASSUME_NONNULL_END
